package pathway.websocket.jetty

import java.net.URI
import java.security.KeyStore
import java.util.concurrent.CompletableFuture
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import org.eclipse.jetty.client.HttpClient
import org.eclipse.jetty.client.transport.HttpClientTransportOverHTTP
import org.eclipse.jetty.io.ClientConnector
import org.eclipse.jetty.util.ssl.SslContextFactory
import org.eclipse.jetty.websocket.client.ClientUpgradeRequest
import org.eclipse.jetty.websocket.client.WebSocketClient
import pathway.websocket.SocketOptions
import pathway.websocket.SocketPeer
import pathway.websocket.SocketUsage
import pathway.websocket.TrackedWebSocketClient
import pathway.websocket.TrackedWriteLimits
import pathway.websocket.TrackedWriterUsage

internal class JettyClient(private val engine: WebSocketClient, private val hub: SocketHub) : TrackedWebSocketClient {

    override val usage: SocketUsage
        get() = hub.usage

    override val writerUsage: TrackedWriterUsage
        get() = hub.writerUsage

    override fun connect(uri: URI): CompletableFuture<SocketPeer> {
        require(isEndpoint(uri)) { INVALID_ENDPOINT }
        val peer = hub.reserve(isInbound = false, secureExpected = uri.scheme.equals(SECURE_SCHEME, ignoreCase = true))
                ?: return CompletableFuture.failedFuture(RejectedExecutionException(CAPACITY_EXHAUSTED))
        val result = CompletableFuture<SocketPeer>()

        try {
            val timeout = hub.options.connectTimeout.inWholeMilliseconds
            val request = ClientUpgradeRequest(uri)
            request.setTimeout(timeout, TimeUnit.MILLISECONDS)
            val pending = PendingUpgrade(engine.httpClient)
            request.tag(pending)
            peer.termination.whenComplete { _, _ -> pending.retire() }
            val handshake = engine.connect(peer, request, pending)
            handshake.orTimeout(timeout, TimeUnit.MILLISECONDS)
            result.whenComplete { _, failure ->
                if (result.isCancelled) {
                    pending.abort(failure)
                    peer.cancel()
                    handshake.cancel(true)
                }
            }
            handshake.whenComplete { _, error ->
                if (error == null) {
                    pending.release()
                    if (!result.complete(peer)) peer.cancel()
                } else {
                    pending.abort(error)
                    peer.cancel()
                    result.completeExceptionally(error)
                }
            }
        } catch (failure: Exception) {
            peer.cancel()
            result.completeExceptionally(failure)
        }

        return result
    }

    override fun close() {
        hub.close()
        engine.stop()
        if (engine.isStopped) hub.writerEngineStopped()
    }

    private fun isEndpoint(uri: URI): Boolean {
        if (uri.host == null || uri.rawUserInfo != null || uri.rawFragment != null) return false
        if (uri.scheme.equals(SECURE_SCHEME, ignoreCase = true)) return true

        // Plaintext does not perform DNS resolution for an arbitrary host, even one that currently resolves to loopback.
        return uri.scheme.equals(LOCAL_SCHEME, ignoreCase = true) && uri.host in LOOPBACK_LITERALS
    }

    companion object {

        private const val SECURE_SCHEME = "wss"
        private const val LOCAL_SCHEME = "ws"
        private const val INVALID_ENDPOINT = "Use an absolute WSS endpoint, or WS at a numeric loopback address, without credentials or fragment."
        private const val CAPACITY_EXHAUSTED = "No client admission slot is available."
        private val LOOPBACK_LITERALS = setOf("127.0.0.1", "[::1]", "[0:0:0:0:0:0:0:1]")

        fun open(
            options: SocketOptions, trust: KeyStore?, trackedLimits: TrackedWriteLimits? = null,
            writer: NativeBinaryWriter = NativeBinaryWriter.DIRECT,
        ): JettyClient {
            val hub = SocketHub(options, trackedLimits, writer)
            val ssl = SslContextFactory.Client()
            ssl.endpointIdentificationAlgorithm = "HTTPS"
            if (trust != null) ssl.trustStore = trust

            val connector = ClientConnector()
            connector.selectors = JettyConfiguration.SELECTORS
            connector.sslContextFactory = ssl
            val http = HttpClient(HttpClientTransportOverHTTP(connector))
            // Each upgrade tag owns one native link; it cannot cancel another peer at the same host.
            http.maxConnectionsPerDestination = 1
            http.maxRequestsQueuedPerDestination = 1
            http.maxDestinations = options.maxConnections
            http.destinationIdleTimeout = options.connectTimeout.inWholeMilliseconds
            // Validate exactly the URI the caller selected; a redirect would otherwise introduce a second destination.
            http.isFollowRedirects = false
            val client = WebSocketClient(http)

            try {
                JettyConfiguration.apply(client, options)
                client.connectTimeout = options.connectTimeout.inWholeMilliseconds
                client.start()

                return JettyClient(client, hub)
            } catch (failure: Exception) {
                hub.close()
                client.stop()
                if (client.isStopped) hub.writerEngineStopped()
                throw failure
            }
        }
    }
}
