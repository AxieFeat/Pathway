package pathway.testkit.network

import java.io.IOException
import java.net.InetSocketAddress
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.ServerSocketChannel
import kotlin.jvm.JvmStatic

/**
 * Local, bounded TCP test fixture. It forwards opaque ordered bytes without terminating TLS, decoding messages or dropping bytes from a live stream.
 * Each instance has one selector worker and no per-message tasks. Close it in the test's lifecycle; it is not a production proxy.
 */
public class TcpFaultRelay private constructor(
    /**
     * Ephemeral listening port on IPv4 loopback.
     */
    public val port: Int,
    private val state: RelayState,
    private val worker: Thread,
) : AutoCloseable {

    /**
     * Samples both directions and pair counts under the same lock, including the final state after [close].
     *
     * @return Immutable consistent counters.
     *
     * @throws IllegalStateException If the fixture worker unexpectedly failed.
     */
    @Throws(IllegalStateException::class)
    public fun snapshot(): RelaySnapshot = state.snapshot()

    /**
     * Pauses or resumes writes in one direction; reads may fill its ring, after which the source sees ordinary TCP backpressure.
     * The opposite direction is unchanged. The change is applied before returning; already-written bytes cannot be recalled.
     *
     * @param direction Direction whose writes to pause or resume.
     * @param enabled Whether writes should be paused.
     *
     * @throws IllegalStateException If this fixture is closed.
     */
    @Throws(IllegalStateException::class)
    public fun setPaused(direction: RelayDirection, enabled: Boolean): Unit {
        state.pause(direction, enabled)
    }

    /**
     * Entering an outage closes both sockets of every active pair and rejects newly accepted sockets. Leaving it admits only fresh pairs.
     * Queued bytes abandoned with a closed connection are counted; this never emulates packet loss by deleting a byte from a continuing stream.
     *
     * @param enabled Whether full-connection outage is active.
     *
     * @throws IllegalStateException If this fixture is closed.
     */
    @Throws(IllegalStateException::class)
    public fun setOutage(enabled: Boolean): Unit {
        state.outage(enabled)
    }

    /**
     * Permanently closes the listener and every live pair, releases buffered bytes, and waits for the single worker to exit.
     * Repeated shutdown is safe; a failure to quiesce is reported instead of being treated as success.
     *
     * @throws IllegalStateException If the worker failed or did not stop by the shutdown deadline.
     * @throws InterruptedException If the caller was interrupted while joining the worker.
     * @throws IOException If closing a local socket failed.
     */
    @Throws(IllegalStateException::class, InterruptedException::class, IOException::class)
    public override fun close() {
        state.stop()
        worker.join(JOIN_MILLIS)
        check(!worker.isAlive) { "Relay worker did not stop before its deadline." }
        state.snapshot()
    }

    public companion object {

        /**
         * Starts a relay bound only to 127.0.0.1. The backend must already resolve to a loopback address; no hostname is resolved here.
         *
         * @param target Resolved local backend with a nonzero TCP port.
         * @param config Independent traffic shapes and resource limits.
         *
         * @return Started test fixture with an ephemeral [port].
         *
         * @throws IllegalArgumentException If the destination is unresolved, wildcard, non-loopback or lacks a port.
         * @throws IOException If the listener or selector cannot be opened.
         */
        @JvmStatic
        @Throws(IllegalArgumentException::class, IOException::class)
        public fun open(target: InetSocketAddress, config: RelayConfig = RelayConfig()): TcpFaultRelay {
            require(target.address?.isLoopbackAddress == true && target.port > 0) { "A resolved loopback target and nonzero port are required." }
            val selector = Selector.open()
            try {
                val listener = ServerSocketChannel.open()
                try {
                    listener.configureBlocking(false)
                    listener.bind(InetSocketAddress("127.0.0.1", 0), config.maxConnections)
                    listener.register(selector, SelectionKey.OP_ACCEPT)
                    val state = RelayState(target, config, listener, selector)
                    val port = (listener.localAddress as InetSocketAddress).port
                    val worker = Thread.ofPlatform().daemon().name("pathway-local-stream-relay").unstarted(state::run)
                    val relay = TcpFaultRelay(port, state, worker)
                    worker.start()

                    return relay
                } catch (failed: Throwable) {
                    listener.close()
                    throw failed
                }
            } catch (failed: Throwable) {
                selector.close()
                throw failed
            }
        }

        private const val JOIN_MILLIS = 5_000L
    }
}
