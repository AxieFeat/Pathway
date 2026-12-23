package pathway.session

import kotlin.jvm.JvmStatic
import kotlin.time.TimeSource

/**
 * Admission and payload budgets shared by sessions on a single serialized I/O owner.
 * Use one per owner with an explicit share of the process budget; do not share across concurrent owners.
 */
public interface SessionGroup {

    /**
     * Count of currently admitted, nonterminal sessions.
     */
    public val openSessions: Int

    /**
     * Combined inbound and outbound application payload bytes retained across sessions.
     */
    public val retainedBytes: Long

    /**
     * Combined message count across sessions, including zero-byte and in-flight messages.
     */
    public val retainedMessages: Int

    /**
     * Admits a session after the adapter establishes its connection. No I/O is performed here.
     *
     * @param limits Per-connection limits; group limits still apply independently.
     *
     * @return Newly admitted session, or null when the admission slots are exhausted.
     *
     * @throws IllegalArgumentException If the group cannot accommodate one maximum-size message.
     */
    @Throws(IllegalArgumentException::class)
    public fun tryOpen(limits: SessionLimits = SessionLimits()): WebSocketSession?

    public companion object {

        /**
         * Creates an empty budget shared by the supplied number of connections.
         *
         * @param maxSessions Maximum concurrently admitted sessions.
         * @param maxBytes Maximum total payload bytes retained by all directions and sessions.
         * @param maxMessages Maximum total count of retained messages.
         * @param timeSource Monotonic time source used for retention and close deadlines.
         *
         * @return Empty owner-confined session group.
         *
         * @throws IllegalArgumentException If any capacity is not positive.
         */
        @JvmStatic
        @Throws(IllegalArgumentException::class)
        public fun create(
            maxSessions: Int,
            maxBytes: Long,
            maxMessages: Int,
            timeSource: TimeSource = TimeSource.Monotonic,
        ): SessionGroup {
            require(maxSessions > 0 && maxBytes > 0L && maxMessages > 0) { INVALID_CAPACITY }

            return SimpleSessionGroup(maxSessions, maxBytes, maxMessages, timeSource)
        }

        private const val INVALID_CAPACITY = "Group capacities must be positive."
    }
}
