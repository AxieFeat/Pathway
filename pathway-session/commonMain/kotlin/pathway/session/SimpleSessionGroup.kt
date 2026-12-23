package pathway.session

import kotlin.time.TimeSource

internal class SimpleSessionGroup(
    private val maxSessions: Int,
    private val maxBytes: Long,
    private val maxMessages: Int,
    private val timeSource: TimeSource,
) : SessionGroup {

    override var openSessions: Int = 0
        private set

    override var retainedBytes: Long = 0L
        private set

    override var retainedMessages: Int = 0
        private set

    override fun tryOpen(limits: SessionLimits): WebSocketSession? {
        require(limits.messageBytes <= maxBytes) { INVALID_GLOBAL_BYTES }
        if (openSessions >= maxSessions) return null

        val session = SimpleWebSocketSession(limits, this, timeSource)
        openSessions++

        return session
    }

    fun canAdmit(bytes: Int): Boolean {
        // Subtract from the limit, rather than adding to a potentially saturated counter.
        return retainedMessages < maxMessages && bytes <= maxBytes - retainedBytes
    }

    fun charge(bytes: Int) {
        retainedBytes += bytes
        retainedMessages++
    }

    fun release(bytes: Int) {
        retainedBytes -= bytes
        retainedMessages--
    }

    fun leave() {
        openSessions--
    }

    private companion object {

        private const val INVALID_GLOBAL_BYTES = "A maximum-size message must fit in the group byte budget."
    }
}
