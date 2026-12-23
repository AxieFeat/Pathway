package pathway.testkit.network

import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import pathway.session.OfferResult
import pathway.session.reconnect.ReconnectFailure
import pathway.websocket.SocketUsage
import pathway.websocket.reconnect.JvmReconnectController

internal class SecureRelayRecoveryTest {

    @Test
    fun anOutageEndsOneWssStreamAndAnExplicitFreshConnectionNeverReplaysTheQueuedMessage() {
        SecureRelayFixture.server().use { server ->
            SecureRelayFixture.relay(server).use { relay ->
                SecureRelayFixture.client().use { client ->
                    JvmReconnectController(client, SecureRelayFixture.target(relay)).use { controller ->
                        val original = SecureRelayFixture.established(controller.open())
                        val first = RelayTestSockets.await(server::pollAccepted)
                        SecureRelayFixture.send(original, BEFORE)
                        SecureRelayFixture.receive(first, BEFORE)
                        SecureRelayFixture.send(first, BEFORE)
                        SecureRelayFixture.receive(original, BEFORE)

                        relay.setPaused(RelayDirection.UPLINK, true)
                        SecureRelayFixture.send(original, PENDING)
                        RelayTestSockets.await { relay.snapshot().takeIf { it.uplink.queued > 0 } }
                        relay.setOutage(true)
                        val outage = relay.snapshot()
                        assertTrue(outage.uplink.abandoned > 0)
                        assertEquals(0, outage.active)
                        RelayTestSockets.conserved(outage)
                        val lost = SecureRelayFixture.closed(original)
                        assertTrue(ReconnectFailure.fromCloseStatus(lost).retryable)
                        SecureRelayFixture.closed(first)
                        assertNull(first.poll())

                        RelayTestSockets.dial(relay.port).use(RelayTestSockets::requireEnd)
                        relay.setPaused(RelayDirection.UPLINK, false)
                        relay.setOutage(false)
                        val fresh = SecureRelayFixture.established(controller.recoverAfter(lost))
                        val second = RelayTestSockets.await(server::pollAccepted)
                        assertEquals(OfferResult.CLOSED, original.send(PENDING))
                        assertNull(second.poll())
                        SecureRelayFixture.send(fresh, AFTER)
                        SecureRelayFixture.receive(second, AFTER)
                        SecureRelayFixture.send(second, AFTER)
                        SecureRelayFixture.receive(fresh, AFTER)

                        fresh.requestClose()
                        assertEquals(1000, SecureRelayFixture.closed(fresh))
                        assertEquals(1000, SecureRelayFixture.closed(second))
                        val done = RelayTestSockets.await { relay.snapshot().takeIf { it.active == 0 } }
                        assertEquals(2, done.opened)
                        assertEquals(1, done.rejected)
                        assertEquals(0, done.upAndDownQueued())
                        assertEquals(SocketUsage(0, 0, 0), client.usage)
                        RelayTestSockets.conserved(done)
                        println("relay-wss-recovery opened=${done.opened} closed=${done.closed} abandonedUp=${done.uplink.abandoned}")
                    }
                }
            }
        }
    }

    @Test
    fun cancellationOfARealPausedTlsHandshakeAndRelayShutdownLeaveNoRetainedBytesOrRetries() {
        SecureRelayFixture.server().use { server ->
            SecureRelayFixture.relay(server).use { relay ->
                relay.setPaused(RelayDirection.DOWNLINK, true)
                SecureRelayFixture.client().use { client ->
                    JvmReconnectController(client, SecureRelayFixture.target(relay)).use { controller ->
                        val ticket = controller.open()
                        val paused = RelayTestSockets.await { relay.snapshot().takeIf { it.downlink.queued > 0 } }
                        assertEquals(1, paused.active)
                        assertEquals(0, paused.downlink.written)
                        assertTrue(paused.downlink.queued <= SecureRelayFixture.config.payloadCapacity / 2)

                        ticket.cancel()
                        val error = assertFailsWith<ExecutionException> { SecureRelayFixture.established(ticket) }
                        assertIs<CancellationException>(error.cause)
                        assertEquals(SocketUsage(0, 0, 0), client.usage)

                        val start = System.nanoTime()
                        relay.close()
                        val elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
                        assertTrue(elapsed < 3_000, "Cancelling the fixture took ${elapsed} ms.")
                        val done = relay.snapshot()
                        assertTrue(done.stopped)
                        assertEquals(0, done.active)
                        assertEquals(1, done.opened)
                        assertEquals(0, done.upAndDownQueued())
                        assertTrue(done.downlink.abandoned > 0)
                        println("relay-wss-cancel closeMs=$elapsed abandonedDown=${done.downlink.abandoned}")
                        assertNull(server.pollAccepted())
                        RelayTestSockets.conserved(done)
                    }
                }
            }
        }
    }

    @Test
    fun aCancelledHandshakeQuiescesThroughAnOpenRelayBeforeItsLifetimeLimit() {
        SecureRelayFixture.server().use { server ->
            SecureRelayFixture.relay(server).use { relay ->
                relay.setPaused(RelayDirection.DOWNLINK, true)
                SecureRelayFixture.client().use { client ->
                    JvmReconnectController(client, SecureRelayFixture.target(relay)).use { controller ->
                        val ticket = controller.open()
                        RelayTestSockets.await { relay.snapshot().takeIf { it.downlink.queued > 0 } }
                        ticket.cancel()
                        val failed = assertFailsWith<ExecutionException> { SecureRelayFixture.established(ticket) }
                        assertIs<CancellationException>(failed.cause)
                        relay.setPaused(RelayDirection.DOWNLINK, false)

                        // Do not stop or disconnect the fixture to manufacture cleanup: both physical legs must release on their own.
                        val ended = RelayTestSockets.await { relay.snapshot().takeIf { it.active == 0 } }
                        assertEquals(false, ended.stopped)
                        assertEquals(0, ended.expired)
                        assertEquals(1, ended.opened)
                        assertEquals(0, ended.upAndDownQueued())
                        assertTrue(ended.lastClosure == RelayClosure.DRAINED || ended.lastClosure == RelayClosure.SOCKET_FAILURE)
                        assertEquals(SocketUsage(0, 0, 0), client.usage)
                        assertNull(server.pollAccepted())
                        RelayTestSockets.conserved(ended)
                    }
                }
            }
        }
    }

    private fun RelaySnapshot.upAndDownQueued(): Long = uplink.queued + downlink.queued

    private companion object {

        private val BEFORE = byteArrayOf(1, 0, -1)
        private val AFTER = byteArrayOf(2, 0, -1)
        private val PENDING = ByteArray(4_096) { index -> (7 + index * 3).toByte() }
    }
}
