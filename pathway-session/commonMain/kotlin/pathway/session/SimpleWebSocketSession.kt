package pathway.session

import kotlin.time.TimeMark
import kotlin.time.TimeSource

internal class SimpleWebSocketSession(
    private val limits: SessionLimits,
    private val group: SimpleSessionGroup,
    private val timeSource: TimeSource,
) : WebSocketSession {

    override var state = SessionState.OPEN
        private set

    override var closeReason: CloseReason? = null
        private set

    override val messageLimit: Int = limits.messageBytes

    override val inbound = MessageQueue(limits.inboundBytes, limits.messagesPerDirection, limits.maxAge, group, timeSource)
    override val outbound = MessageQueue(limits.outboundBytes, limits.messagesPerDirection, limits.maxAge, group, timeSource)

    override val isReadyToClose: Boolean
        get() = state == SessionState.CLOSING && outbound.messages == 0

    private var activeWrite: SimpleOutboundWrite? = null
    private var closeDeadline: TimeMark? = null

    override fun send(payload: ByteArray): OfferResult {
        tick()
        if (state != SessionState.OPEN) return OfferResult.CLOSED
        require(payload.size <= messageLimit) { INVALID_LOCAL_SIZE }

        return outbound.offer(payload)
    }

    override fun receiveBinary(payload: ByteArray): OfferResult {
        tick()
        if (state != SessionState.OPEN) return OfferResult.CLOSED
        if (payload.size > messageLimit) {
            terminate(CloseReason.MESSAGE_TOO_LARGE)

            return OfferResult.CLOSED
        }

        return inbound.offer(payload)
    }

    override fun receiveText() {
        terminate(CloseReason.TEXT_MESSAGE)
    }

    override fun readNext(consumer: (BorrowedBytes) -> Unit): Boolean {
        tick()
        val message = inbound.acquire() ?: return false

        try {
            consumer(message)
        } finally {
            // A callback may cancel the connection; identity-checked release remains idempotent.
            try {
                tick()
            } finally {
                inbound.release(message)
            }
        }

        return true
    }

    override fun nextWrite(): OutboundWrite? {
        tick()
        val message = outbound.acquire() ?: return null

        val write = SimpleOutboundWrite(message) { isSuccess ->
            finishWrite(message, isSuccess)
        }
        activeWrite = write

        return write
    }

    override fun requestClose() {
        tick()
        if (state != SessionState.OPEN) return

        closeDeadline = timeSource.markNow() + limits.closeGrace
        state = SessionState.CLOSING
    }

    override fun peerClosed() {
        tick()

        terminate(if (isReadyToClose) CloseReason.GRACEFUL else CloseReason.PEER_CLOSED)
    }

    override fun cancel() {
        terminate(CloseReason.CANCELLED)
    }

    override fun tick() {
        if (state == SessionState.CLOSED) return

        if (closeDeadline?.hasPassedNow() == true) {
            terminate(CloseReason.CLOSE_TIMEOUT)
        } else if (inbound.isExpired() || outbound.isExpired()) {
            terminate(CloseReason.BACKLOG_EXPIRED)
        }
    }

    private fun finishWrite(message: RetainedMessage, isSuccess: Boolean) {
        tick()
        if (state == SessionState.CLOSED) return

        if (isSuccess) {
            activeWrite = null
            outbound.release(message)
        } else {
            terminate(CloseReason.WRITE_FAILED)
        }
    }

    private fun terminate(reason: CloseReason) {
        if (state == SessionState.CLOSED) return

        state = SessionState.CLOSED
        closeReason = reason
        closeDeadline = null

        activeWrite?.revoke()
        activeWrite = null
        inbound.clear()
        outbound.clear()
        group.leave()
    }

    private companion object {

        private const val INVALID_LOCAL_SIZE = "Outbound message exceeds the configured maximum."
    }
}
