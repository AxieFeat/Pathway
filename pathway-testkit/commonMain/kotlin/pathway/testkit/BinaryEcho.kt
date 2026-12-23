package pathway.testkit

import kotlin.jvm.JvmStatic
import kotlin.time.TestTimeSource
import pathway.session.OfferResult
import pathway.session.SessionGroup
import pathway.session.SessionLimits
import pathway.session.WebSocketSession

/**
 * Deterministic in-memory binary echo through two independent session endpoints.
 * It exercises the ownership boundary, not a network stack or a TLS connection.
 */
public object BinaryEcho {

    private const val PEERS = 2
    private const val SIMULTANEOUS_MESSAGES = 2
    private const val TRANSFER_BYTES = SessionLimits.MAX_MESSAGE_BYTES.toLong() * SIMULTANEOUS_MESSAGES
    private const val ADMISSION_FAILED = "The reserved echo admission slot was unavailable."
    private const val WRITE_MISSING = "Echo endpoint has no pending write."
    private const val RECEIVE_FAILED = "Echo endpoint did not consume the delivered message."
    private const val OFFER_FAILED = "A provisioned echo queue rejected the message."

    /**
     * Runs one complete round trip against a fixed virtual clock and releases both endpoints.
     *
     * @param payload Opaque complete message, including an empty one.
     *
     * @return Caller-owned copy delivered to the first endpoint.
     *
     * @throws IllegalArgumentException If the message exceeds [SessionLimits.MAX_MESSAGE_BYTES].
     * @throws IllegalStateException If a required endpoint contract fails.
     */
    @JvmStatic
    @Throws(IllegalArgumentException::class, IllegalStateException::class)
    public fun roundTrip(payload: ByteArray): ByteArray {
        val group = SessionGroup.create(PEERS, TRANSFER_BYTES, SIMULTANEOUS_MESSAGES, TestTimeSource())
        val first = checkNotNull(group.tryOpen()) { ADMISSION_FAILED }
        val second = checkNotNull(group.tryOpen()) { ADMISSION_FAILED }

        try {
            accepted(first.send(payload))
            transfer(first, second)
            val echoed = second.readNext { message ->
                accepted(second.send(message.copy()))
            }
            check(echoed) { RECEIVE_FAILED }

            transfer(second, first)
            var reply: ByteArray? = null
            first.readNext { message ->
                reply = message.copy()
            }

            return checkNotNull(reply) { RECEIVE_FAILED }
        } finally {
            second.cancel()
            first.cancel()
        }
    }

    private fun transfer(source: WebSocketSession, destination: WebSocketSession) {
        val write = checkNotNull(source.nextWrite()) { WRITE_MISSING }

        accepted(destination.receiveBinary(write.bytes.copy()))
        write.complete()
    }

    private fun accepted(result: OfferResult) {
        check(result == OfferResult.ACCEPTED) { OFFER_FAILED }
    }
}
