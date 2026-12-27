package pathway.websocket.jetty

import java.net.InetSocketAddress
import javax.net.ssl.SSLContext
import org.eclipse.jetty.http.HttpStatus
import org.eclipse.jetty.http.HttpVersion
import org.eclipse.jetty.server.HttpConfiguration
import org.eclipse.jetty.server.HttpConnectionFactory
import org.eclipse.jetty.server.NetworkConnectionLimit
import org.eclipse.jetty.server.Response
import org.eclipse.jetty.server.SecureRequestCustomizer
import org.eclipse.jetty.server.Server
import org.eclipse.jetty.server.ServerConnector
import org.eclipse.jetty.server.SslConnectionFactory
import org.eclipse.jetty.server.handler.ContextHandler
import org.eclipse.jetty.util.ssl.SslContextFactory
import org.eclipse.jetty.websocket.server.WebSocketUpgradeHandler
import pathway.websocket.JvmWebSocketServer
import pathway.websocket.SocketOptions
import pathway.websocket.SocketPeer
import pathway.websocket.SocketUsage
import pathway.websocket.TrackedWebSocketServer
import pathway.websocket.TrackedWriteLimits
import pathway.websocket.TrackedWriterUsage

internal class JettyServer(
    private val engine: Server,
    private val hub: SocketHub,
    override val port: Int,
) : TrackedWebSocketServer {

    override val usage: SocketUsage
        get() = hub.usage

    override val writerUsage: TrackedWriterUsage
        get() = hub.writerUsage

    override fun pollAccepted(): SocketPeer? = hub.pollAccepted()

    override fun close() {
        hub.close()
        engine.stop()
        if (engine.isStopped) hub.writerEngineStopped()
    }

    companion object {

        fun open(
            address: InetSocketAddress, options: SocketOptions, context: SSLContext?, trackedLimits: TrackedWriteLimits? = null,
            writer: NativeBinaryWriter = NativeBinaryWriter.DIRECT,
        ): JettyServer {
            val hub = SocketHub(options, trackedLimits, writer)
            val server = Server()

            try {
                val connector = connector(server, context)
                connector.host = address.hostString
                connector.port = address.port
                connector.idleTimeout = options.idleTimeout.inWholeMilliseconds
                server.addConnector(connector)
                server.addBean(NetworkConnectionLimit(options.maxConnections, server))

                val route = ContextHandler("/")
                server.handler = route
                route.handler = WebSocketUpgradeHandler.from(server, route) { container ->
                    JettyConfiguration.apply(container, options)
                    container.addMapping(JvmWebSocketServer.PATH) { request, response, callback ->
                        // Keep the relationship between wire parts and retained payload capacity explicit.
                        response.extensions = emptyList()
                        val peer = hub.reserve(isInbound = true, secureExpected = context != null)
                        if (peer == null) Response.writeError(request, response, callback, HttpStatus.SERVICE_UNAVAILABLE_503)
                        peer
                    }
                }

                server.start()

                return JettyServer(server, hub, connector.localPort)
            } catch (failure: Exception) {
                hub.close()
                server.stop()
                if (server.isStopped) hub.writerEngineStopped()
                throw failure
            }
        }

        private fun connector(server: Server, context: SSLContext?): ServerConnector {
            val http = HttpConfiguration()
            if (context == null) {
                return ServerConnector(server, JettyConfiguration.ACCEPTORS, JettyConfiguration.SELECTORS, HttpConnectionFactory(http))
            }

            val tls = SslContextFactory.Server()
            tls.sslContext = context
            http.addCustomizer(SecureRequestCustomizer())

            return ServerConnector(
                server,
                JettyConfiguration.ACCEPTORS,
                JettyConfiguration.SELECTORS,
                SslConnectionFactory(tls, HttpVersion.HTTP_1_1.asString()),
                HttpConnectionFactory(http),
            )
        }
    }
}
