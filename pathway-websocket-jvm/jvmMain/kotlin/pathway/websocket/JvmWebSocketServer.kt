package pathway.websocket

import java.net.InetSocketAddress
import javax.net.ssl.SSLContext
import kotlin.jvm.JvmStatic
import pathway.websocket.jetty.JettyServer

/**
 * A listening JVM transport. Cleartext listeners are restricted to IPv4 loopback; other binds require standard TLS.
 */
public interface JvmWebSocketServer : AutoCloseable {

    /**
     * Actual port after binding, including when an ephemeral port was requested.
     */
    public val port: Int

    /**
     * Current endpoint and portable application queue usage.
     */
    public val usage: SocketUsage

    /**
     * Obtains a newly established incoming peer without blocking. Closed, unclaimed peers are removed automatically.
     *
     * @return Next accepted connection, or null if none is available.
     */
    public fun pollAccepted(): SocketPeer?

    /**
     * Stops this engine and cancels all remaining peers. Call from application lifecycle code, not an engine callback.
     *
     * @throws Exception If engine shutdown fails.
     */
    @Throws(Exception::class)
    public override fun close()

    public companion object {

        /**
         * URI path of the binary endpoint.
         */
        public const val PATH: String = "/session"

        /**
         * Starts a cleartext development listener on 127.0.0.1 only.
         *
         * @param options Admission, time and memory limits.
         * @param port Local port; zero requests an available ephemeral port.
         *
         * @return Started server.
         *
         * @throws Exception If the port is invalid, the bind fails, or engine startup fails.
         */
        @JvmStatic
        @Throws(Exception::class)
        public fun listenLoopback(options: SocketOptions = SocketOptions(), port: Int = 0): JvmWebSocketServer {
            return JettyServer.open(InetSocketAddress(LOOPBACK, port), options, null)
        }

        /**
         * Starts a WSS listener using a caller-configured standard TLS context with the server's certificate and key.
         *
         * @param address Interface and port on which to bind.
         * @param context Initialized server-side TLS context.
         * @param options Admission, time and memory limits.
         *
         * @return Started secure server.
         *
         * @throws Exception If the bind or TLS engine startup fails.
         */
        @JvmStatic
        @Throws(Exception::class)
        public fun listenTls(address: InetSocketAddress, context: SSLContext, options: SocketOptions = SocketOptions()): JvmWebSocketServer {
            return JettyServer.open(address, options, context)
        }

        /**
         * Starts the selected single tracked-write development listener, restricted to numeric IPv4 loopback.
         *
         * @param options Admission and session limits.
         * @param limits Separate local detached-write credit.
         * @param port Local port; zero chooses an ephemeral port.
         *
         * @return Listener whose accepted peers implement [TrackedSocketPeer].
         *
         * @throws Exception If startup fails.
         */
        @JvmStatic
        @Throws(Exception::class)
        public fun listenLoopbackTracked(
            options: SocketOptions = SocketOptions(), limits: TrackedWriteLimits = TrackedWriteLimits(), port: Int = 0,
        ): TrackedWebSocketServer = JettyServer.open(InetSocketAddress(LOOPBACK, port), options, null, limits)

        /**
         * Starts the selected single tracked-write WSS endpoint using the caller's initialized server TLS context.
         *
         * @param address Interface and port on which to bind.
         * @param context Initialized server-side TLS context.
         * @param options Admission and session limits.
         * @param limits Separate local detached-write credit.
         *
         * @return Listener whose accepted peers implement [TrackedSocketPeer].
         *
         * @throws Exception If startup fails.
         */
        @JvmStatic
        @Throws(Exception::class)
        public fun listenTlsTracked(
            address: InetSocketAddress, context: SSLContext, options: SocketOptions = SocketOptions(),
            limits: TrackedWriteLimits = TrackedWriteLimits(),
        ): TrackedWebSocketServer = JettyServer.open(address, options, context, limits)

        private const val LOOPBACK = "127.0.0.1"
    }
}
