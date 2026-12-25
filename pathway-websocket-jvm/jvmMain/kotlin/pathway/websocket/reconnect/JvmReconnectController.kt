package pathway.websocket.reconnect

import java.net.URI
import kotlin.random.Random
import pathway.session.reconnect.ReconnectFailure
import pathway.session.reconnect.ReconnectJitter
import pathway.session.reconnect.ReconnectPolicy
import pathway.websocket.JvmWebSocketClient
import pathway.websocket.TerminationOrigin
import pathway.websocket.TransportTermination

/**
 * Owns at most one pending acquisition for a fixed URI. It does not own the underlying client, any handed-off peer, or application state.
 * Connections which open and immediately close cannot silently restart the attempt budget: the caller explicitly requests each outage recovery.
 *
 * @param client Reusable asynchronous transport client. Installation and trust configuration remain on the client.
 * @param target Endpoint reused without redirection across this controller's attempts.
 * @param policy Finite limits for each explicit acquisition.
 * @param jitter Nonblocking local source of retry offsets. The default is ordinary scheduling randomness.
 */
public class JvmReconnectController(
    private val client: JvmWebSocketClient,
    private val target: URI,
    private val policy: ReconnectPolicy = ReconnectPolicy(),
    private val jitter: ReconnectJitter = ReconnectJitter { maximum -> Random.nextLong(maximum + 1) },
) : AutoCloseable {

    private var active: ReconnectRun? = null
    private var isClosed = false

    /**
     * Starts initial acquisition; the first attempt does not incur retry backoff.
     *
     * @return Cancel handle and read-only result for this episode alone.
     * @throws IllegalStateException If this controller is closed or already acquiring a peer.
     */
    @Throws(IllegalStateException::class)
    public fun open(): ReconnectTicket = start(null)

    /**
     * Requests a fresh peer after link loss. Normal, unknown, trust and protocol close statuses fail without touching the network.
     * Do not pass an intentional local abort as link loss: status 1006 alone cannot distinguish the two.
     *
     * @param previousCloseStatus Observed close status from the old peer.
     * @return One bounded acquisition; no prior messages or authentication state follow the peer.
     * @throws IllegalStateException If this controller is closed or already has an active acquisition.
     */
    @Throws(IllegalStateException::class)
    public fun recoverAfter(previousCloseStatus: Int): ReconnectTicket = start(ReconnectFailure.fromCloseStatus(previousCloseStatus))

    /**
     * Requests a fresh peer with known terminal provenance. Caller cancellation, requested close, policy/deadline
     * closure and unknown provenance never initiate another dial, regardless of the raw status.
     *
     * @param previous Exact terminal observation from the retired connection.
     * @return One bounded acquisition, or a terminal refusal without network access.
     * @throws IllegalStateException If this controller is closed or already has an active acquisition.
     */
    @Throws(IllegalStateException::class)
    public fun recoverAfter(previous: TransportTermination): ReconnectTicket {
        val failure = when (previous.origin) {
            TerminationOrigin.PEER_CLOSE, TerminationOrigin.TRANSPORT_FAILURE -> ReconnectFailure.fromCloseStatus(previous.status)
            TerminationOrigin.LOCAL_REQUEST -> ReconnectFailure.NORMAL
            TerminationOrigin.LOCAL_CANCEL -> ReconnectFailure.CANCELLED
            else -> ReconnectFailure.REFUSED
        }

        return start(failure)
    }

    /**
     * Stops the current acquisition and rejects new ones. The reusable transport client and transferred peers remain caller-owned.
     */
    public override fun close() {
        val pending = synchronized(this) {
            isClosed = true
            active
        }
        pending?.cancel()
    }

    private fun start(previous: ReconnectFailure?): ReconnectTicket {
        val run = synchronized(this) {
            check(!isClosed && active == null) { UNAVAILABLE }
            ReconnectRun(client, target, policy, jitter, ::finished).also { next -> active = next }
        }
        run.start(previous)

        return run
    }

    @Synchronized
    private fun finished(run: ReconnectRun) {
        if (active === run) active = null
    }

    private companion object {

        private const val UNAVAILABLE = "The reconnect controller is closed or already has an active episode."
    }
}
