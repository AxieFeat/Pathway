package pathway.testkit.network

import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import pathway.session.OfferResult
import pathway.session.SessionLimits
import pathway.websocket.JvmWebSocketClient
import pathway.websocket.JvmWebSocketServer
import pathway.websocket.SocketOptions
import pathway.websocket.SocketPeer
import pathway.websocket.reconnect.ReconnectTicket

internal object SecureRelayFixture {

    val options = SocketOptions(
        session = SessionLimits(maxAge = 8.seconds),
        maxConnections = 2,
        maxMessages = 8,
        connectTimeout = 5.seconds,
    )
    val config = RelayConfig(
        uplink = RelayShape(4.milliseconds, 1.milliseconds, 262_144, 0),
        downlink = RelayShape(6.milliseconds, 1.milliseconds, 196_608, 2),
        maxConnections = 1,
        chunkBytes = 256,
        slotsPerDirection = 8,
    )

    fun server(): JvmWebSocketServer = JvmWebSocketServer.listenTls(RelayTestSockets.address(0), RelayIdentity.shared.context, options)

    fun client(settings: SocketOptions = options): JvmWebSocketClient = JvmWebSocketClient.open(settings, RelayIdentity.shared.trust)

    fun relay(server: JvmWebSocketServer): TcpFaultRelay = TcpFaultRelay.open(RelayTestSockets.address(server.port), config)

    fun target(relay: TcpFaultRelay): URI = URI("wss://localhost:${relay.port}${JvmWebSocketServer.PATH}")

    fun connect(client: JvmWebSocketClient, relay: TcpFaultRelay): SocketPeer {
        return client.connect(target(relay)).get(RelayTestSockets.WAIT_SECONDS, TimeUnit.SECONDS)
    }

    fun established(ticket: ReconnectTicket): SocketPeer {
        return ticket.connection.toCompletableFuture().get(RelayTestSockets.WAIT_SECONDS, TimeUnit.SECONDS)
    }

    fun closed(peer: SocketPeer): Int = peer.termination.toCompletableFuture().get(RelayTestSockets.WAIT_SECONDS, TimeUnit.SECONDS)

    fun receive(peer: SocketPeer, bytes: ByteArray) {
        assertContentEquals(bytes, RelayTestSockets.await(peer::poll))
    }

    fun send(peer: SocketPeer, bytes: ByteArray) {
        assertEquals(OfferResult.ACCEPTED, peer.send(bytes))
    }
}
