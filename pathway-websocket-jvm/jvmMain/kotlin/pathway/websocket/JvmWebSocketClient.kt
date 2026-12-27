package pathway.websocket

import java.net.URI
import java.security.KeyStore
import java.util.concurrent.CompletableFuture
import kotlin.jvm.JvmStatic
import pathway.websocket.jetty.JettyClient

/**
 * A reusable JVM socket client. WSS uses standard certificate validation and hostname verification.
 */
public interface JvmWebSocketClient : AutoCloseable {

    /**
     * Current endpoint and portable application queue usage.
     */
    public val usage: SocketUsage

    /**
     * Opens a connection asynchronously. Cancelling the returned future also releases a pending upgrade. HTTP redirects are not followed.
     *
     * @param uri Absolute WSS URI, or WS with an explicit numeric loopback address.
     *
     * @return Future established peer; capacity and transport failures complete it exceptionally.
     *
     * @throws IllegalArgumentException If the URI is not an allowed endpoint.
     */
    @Throws(IllegalArgumentException::class)
    public fun connect(uri: URI): CompletableFuture<SocketPeer>

    /**
     * Stops this engine and cancels all remaining peers. Call from application lifecycle code, not an engine callback.
     *
     * @throws Exception If engine shutdown fails.
     */
    @Throws(Exception::class)
    public override fun close()

    public companion object {

        /**
         * Starts a reusable transport with system trust or a caller-owned CA store. No trust-all mode is provided.
         *
         * @param options Admission, time and memory limits.
         * @param trustedCertificates Optional trusted certificate store; null selects the platform default.
         *
         * @return Started client.
         *
         * @throws Exception If the engine cannot start.
         */
        @JvmStatic
        @Throws(Exception::class)
        public fun open(options: SocketOptions = SocketOptions(), trustedCertificates: KeyStore? = null): JvmWebSocketClient {
            return JettyClient.open(options, trustedCertificates)
        }

        /**
         * Starts an explicitly selected single tracked-write client, using the same TLS and endpoint validation.
         *
         * @param options Admission and session limits.
         * @param limits Separate local detached-write credit.
         * @param trustedCertificates Optional trusted CA store; null selects system trust.
         *
         * @return Client whose established peers implement [TrackedSocketPeer].
         *
         * @throws Exception If the engine cannot start.
         */
        @JvmStatic
        @Throws(Exception::class)
        public fun openTracked(
            options: SocketOptions = SocketOptions(), limits: TrackedWriteLimits = TrackedWriteLimits(),
            trustedCertificates: KeyStore? = null,
        ): TrackedWebSocketClient = JettyClient.open(options, trustedCertificates, limits)
    }
}
