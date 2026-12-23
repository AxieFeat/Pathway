package pathway.websocket.reconnect

import java.net.InetSocketAddress
import java.net.URI
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import pathway.session.OfferResult
import pathway.session.reconnect.ReconnectFailure
import pathway.session.reconnect.ReconnectPolicy
import pathway.session.reconnect.ReconnectStop
import pathway.websocket.JvmWebSocketClient
import pathway.websocket.JvmWebSocketServer
import pathway.websocket.LoopbackFixtures
import pathway.websocket.SocketPeer
import pathway.websocket.SocketUsage
import pathway.websocket.TlsFixture

internal class ReconnectLoopbackTest {

    @Test
    fun refusedDialThenRestartedWssReturnsAFreshPeerWithoutReplayingOldBytes() {
        val fixture = TlsFixture.create()
        val firstServer = JvmWebSocketServer.listenTls(InetSocketAddress(LOOPBACK, 0), fixture.serverContext, LoopbackFixtures.options)
        val address = InetSocketAddress(LOOPBACK, firstServer.port)
        val target = endpoint(firstServer.port)
        try {
            JvmWebSocketClient.open(LoopbackFixtures.options, fixture.trust).use { client ->
                val observed = ObservedDialer(client)
                JvmReconnectController(observed, target, POLICY) { upper -> upper }.use { controller ->
                    val original = await(controller.open())
                    val first = LoopbackFixtures.awaitValue(firstServer::pollAccepted)
                    assertEquals(OfferResult.ACCEPTED, original.send(OLD))
                    assertContentEquals(OLD, LoopbackFixtures.awaitValue(first::poll))
                    first.cancel()
                    val lost = LoopbackFixtures.status(original)
                    assertTrue(ReconnectFailure.fromCloseStatus(lost).retryable)
                    firstServer.close()

                    val ticket = controller.recoverAfter(lost)
                    observed.firstFailure.get(WAIT, TimeUnit.SECONDS)
                    JvmWebSocketServer.listenTls(address, fixture.serverContext, LoopbackFixtures.options).use { restarted ->
                        val recovered = await(ticket)
                        val next = LoopbackFixtures.awaitValue(restarted::pollAccepted)
                        assertNull(next.poll())
                        assertEquals(OfferResult.CLOSED, original.send(OLD))
                        assertEquals(OfferResult.ACCEPTED, recovered.send(NEW))
                        assertContentEquals(NEW, LoopbackFixtures.awaitValue(next::poll))
                        assertEquals(OfferResult.ACCEPTED, next.send(NEW))
                        assertContentEquals(NEW, LoopbackFixtures.awaitValue(recovered::poll))
                        assertTrue(observed.count.get() in 3..(POLICY.maxAttempts + 1))
                        recovered.requestClose()
                        assertEquals(1000, LoopbackFixtures.status(recovered))
                    }
                }
                assertEquals(SocketUsage(0, 0, 0), client.usage)
            }
        } finally {
            firstServer.close()
        }
    }

    @Test
    fun untrustedIdentityAndRejectedRouteAreNotRetried() {
        val fixture = TlsFixture.create()
        JvmWebSocketServer.listenTls(InetSocketAddress(LOOPBACK, 0), fixture.serverContext, LoopbackFixtures.options).use { server ->
            JvmWebSocketClient.open(LoopbackFixtures.options).use { client ->
                assertRefusedOnce(client, endpoint(server.port), ReconnectFailure.TRUST)
            }
            JvmWebSocketClient.open(LoopbackFixtures.options, fixture.trust).use { client ->
                assertRefusedOnce(client, URI("wss://localhost:${server.port}/not-present"), ReconnectFailure.REFUSED)
            }
            assertNull(server.pollAccepted())
        }
    }

    private fun assertRefusedOnce(client: JvmWebSocketClient, endpoint: URI, expected: ReconnectFailure) {
        val observed = ObservedDialer(client)
        JvmReconnectController(observed, endpoint, POLICY).use { controller ->
            val error = assertFailsWith<ExecutionException> { await(controller.open()) }
            val refused = assertIs<ReconnectException>(error.cause)
            assertEquals(ReconnectStop.PERMANENT_FAILURE, refused.reason)
            assertEquals(expected, refused.failure)
            assertEquals(1, refused.attempts)
            assertEquals(1, observed.count.get())
            assertEquals(SocketUsage(0, 0, 0), client.usage)
        }
    }

    private fun endpoint(port: Int): URI = URI("wss://localhost:$port${JvmWebSocketServer.PATH}")

    private fun await(ticket: ReconnectTicket): SocketPeer = ticket.connection.toCompletableFuture().get(WAIT, TimeUnit.SECONDS)

    private companion object {

        private const val WAIT = 15L
        private const val LOOPBACK = "127.0.0.1"
        private val OLD = byteArrayOf(1, 0, -1)
        private val NEW = byteArrayOf(2, 0, -1)
        private val POLICY = ReconnectPolicy(8, 120.milliseconds, 400.milliseconds, 3.seconds, 12.seconds)
    }
}
