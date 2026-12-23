package pathway.session

import kotlin.time.Duration
import kotlin.time.TimeSource

internal class MessageQueue(
    private val byteLimit: Int,
    private val countLimit: Int,
    private val maxAge: Duration,
    private val group: SimpleSessionGroup,
    private val timeSource: TimeSource,
) : QueueLoad {

    override var bytes: Int = 0
        private set

    override var messages: Int = 0
        private set

    private val pending = ArrayDeque<RetainedMessage>()
    private var active: RetainedMessage? = null

    fun offer(payload: ByteArray): OfferResult {
        if (messages >= countLimit || payload.size > byteLimit - bytes || !group.canAdmit(payload.size)) {
            return OfferResult.WOULD_BLOCK
        }

        // Copy only after all limits pass. Commit accounting only once the queue owns the allocation.
        val message = RetainedMessage(payload, timeSource.markNow() + maxAge)
        pending.addLast(message)
        bytes += message.byteCount
        messages++
        group.charge(message.byteCount)

        return OfferResult.ACCEPTED
    }

    fun acquire(): RetainedMessage? {
        if (active != null) return null

        val message = pending.removeFirstOrNull()
        active = message

        return message
    }

    fun release(message: RetainedMessage) {
        // A reentrant close may already have retired this exact borrow.
        if (active !== message) return

        active = null
        retire(message)
    }

    fun isExpired(): Boolean {
        // A leased message is always older than every queued message in the same FIFO.
        val oldest = active ?: pending.firstOrNull()

        return oldest?.deadline?.hasPassedNow() == true
    }

    fun clear() {
        val message = active
        if (message != null) release(message)

        while (pending.isNotEmpty()) {
            retire(pending.removeFirst())
        }
    }

    private fun retire(message: RetainedMessage) {
        message.revoke()
        bytes -= message.byteCount
        messages--
        group.release(message.byteCount)
    }
}
