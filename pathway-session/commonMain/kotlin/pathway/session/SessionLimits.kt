package pathway.session

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Bounds for one open connection. Counts include queued and borrowed messages.
 *
 * @param messageBytes Largest complete binary message in either direction.
 * @param inboundBytes Maximum inbound payload bytes retained by this session.
 * @param outboundBytes Maximum outbound payload bytes retained by this session.
 * @param messagesPerDirection Maximum number of messages in each direction, including empty messages.
 * @param maxAge Maximum residence time including an outstanding borrow or write.
 * @param closeGrace Maximum time allowed for a graceful shutdown.
 *
 * @throws IllegalArgumentException If a bound is invalid or cannot accommodate one maximum-size message.
 */
public data class SessionLimits @Throws(IllegalArgumentException::class) constructor(
    /**
     * Largest accepted complete binary message.
     */
    public val messageBytes: Int = MAX_MESSAGE_BYTES,

    /**
     * Maximum retained inbound payload bytes.
     */
    public val inboundBytes: Int = DEFAULT_INBOUND_BYTES,

    /**
     * Maximum retained outbound payload bytes.
     */
    public val outboundBytes: Int = DEFAULT_OUTBOUND_BYTES,

    /**
     * Maximum retained message count per direction.
     */
    public val messagesPerDirection: Int = DEFAULT_MESSAGES,

    /**
     * Maximum local residence time for one message.
     */
    public val maxAge: Duration = DEFAULT_MAX_AGE,

    /**
     * Maximum time to finish a requested graceful close.
     */
    public val closeGrace: Duration = DEFAULT_CLOSE_GRACE,
) {

    init {
        require(messageBytes in MIN_CAPACITY..MAX_MESSAGE_BYTES) { INVALID_MESSAGE_SIZE }
        require(inboundBytes >= messageBytes && outboundBytes >= messageBytes) { INVALID_QUEUE_SIZE }
        require(messagesPerDirection >= MIN_CAPACITY) { INVALID_COUNT }

        require(maxAge.isPositive() && maxAge.isFinite()) { INVALID_AGE }
        require(closeGrace.isPositive() && closeGrace.isFinite()) { INVALID_GRACE }
    }

    public companion object {

        /**
         * Maximum complete binary message, including any consumer-defined header.
         */
        public const val MAX_MESSAGE_BYTES: Int = 65_536

        private const val MIN_CAPACITY = 1
        private const val DEFAULT_INBOUND_BYTES = 131_072
        private const val DEFAULT_OUTBOUND_BYTES = 262_144
        private const val DEFAULT_MESSAGES = 256
        private const val INVALID_MESSAGE_SIZE = "Message size is outside the supported range."
        private const val INVALID_QUEUE_SIZE = "A queue must accommodate one maximum-size message."
        private const val INVALID_COUNT = "Message count must be positive."
        private const val INVALID_AGE = "Message age must be finite and positive."
        private const val INVALID_GRACE = "Close grace must be finite and positive."

        private val DEFAULT_MAX_AGE = 200.milliseconds
        private val DEFAULT_CLOSE_GRACE = 2.seconds
    }
}
