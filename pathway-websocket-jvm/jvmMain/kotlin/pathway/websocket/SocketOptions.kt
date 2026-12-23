package pathway.websocket

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import pathway.session.SessionLimits

/**
 * Limits for one JVM client or listening server. Each endpoint reserves an admission slot before its upgrade completes.
 *
 * @param session Per-connection application budgets and maximum complete binary message.
 * @param maxConnections Simultaneous admitted, opening or closing peers.
 * @param maxBytes Aggregate application payload bytes retained by the session group.
 * @param maxMessages Aggregate retained application messages, including empty messages.
 * @param connectTimeout Deadline for an unfinished upgrade after reserving a peer slot.
 * @param idleTimeout Idle limit for an underlying connection, including a server socket not yet admitted for upgrade.
 * @param maxParts Maximum library-delivered binary parts per complete message, including empty parts.
 * @param assemblyTimeout Deadline from the first nonfinal part until completion; it is not extended by later parts.
 *
 * @throws IllegalArgumentException If a bound or engine timeout is invalid.
 */
public data class SocketOptions @Throws(IllegalArgumentException::class) constructor(
    public val session: SessionLimits = SessionLimits(),
    public val maxConnections: Int = DEFAULT_CONNECTIONS,
    public val maxBytes: Long = DEFAULT_BYTES,
    public val maxMessages: Int = DEFAULT_MESSAGES,
    public val connectTimeout: Duration = DEFAULT_CONNECT_TIMEOUT,
    public val idleTimeout: Duration = DEFAULT_IDLE_TIMEOUT,
    public val maxParts: Int = DEFAULT_PARTS,
    public val assemblyTimeout: Duration = DEFAULT_ASSEMBLY_TIMEOUT,
) {

    init {
        require(maxConnections > 0 && maxBytes >= session.messageBytes && maxMessages > 0) { INVALID_CAPACITY }
        require(maxParts > 0) { INVALID_CAPACITY }
        require(assemblyTimeout.isFinite() && assemblyTimeout.inWholeMilliseconds in MIN_MILLIS..MAX_TIMEOUT_MILLIS) { INVALID_TIMEOUT }
        require(connectTimeout.isFinite() && connectTimeout.inWholeMilliseconds in MIN_MILLIS..MAX_TIMEOUT_MILLIS) { INVALID_TIMEOUT }
        require(idleTimeout.isFinite() && idleTimeout.inWholeMilliseconds in MIN_MILLIS..MAX_TIMEOUT_MILLIS) { INVALID_TIMEOUT }
    }

    private companion object {

        private const val DEFAULT_PARTS = 64
        private const val DEFAULT_CONNECTIONS = 64
        private const val DEFAULT_BYTES = 8_388_608L
        private const val DEFAULT_MESSAGES = 4_096
        private const val MIN_MILLIS = 1L
        private const val MAX_TIMEOUT_MILLIS = 86_400_000L
        private const val INVALID_CAPACITY = "A positive admission and message budget must fit at least one full message."
        private const val INVALID_TIMEOUT = "Engine timeouts must be between one millisecond and one day."

        private val DEFAULT_CONNECT_TIMEOUT = 5.seconds
        private val DEFAULT_ASSEMBLY_TIMEOUT = 2.seconds
        private val DEFAULT_IDLE_TIMEOUT = 30.seconds
    }
}
