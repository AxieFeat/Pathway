package pathway.testkit.network

import java.net.URI
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import pathway.session.OfferResult
import pathway.websocket.JvmWebSocketServer
import pathway.websocket.SocketUsage

internal class SecureRelayFlowTest {

    @Test
    fun aStalledDownlinkAndSlowApplicationRespectBothBudgetsWithoutChangingMessageOrder() {
        SecureRelayFixture.server().use { server ->
            SecureRelayFixture.relay(server).use { relay ->
                SecureRelayFixture.client(SecureRelayFixture.options.copy(maxMessages = 1)).use { client ->
                    val receiver = SecureRelayFixture.connect(client, relay)
                    val sender = RelayTestSockets.await(server::pollAccepted)
                    val first = ByteArray(8_192) { index -> (index * 19).toByte() }
                    relay.setPaused(RelayDirection.DOWNLINK, true)
                    val paused = relay.snapshot()

                    SecureRelayFixture.send(sender, first)
                    val slotLimit = SecureRelayFixture.config.slotsPerDirection
                    val full = RelayTestSockets.await { relay.snapshot().takeIf { it.downlink.occupiedSlots == slotLimit } }
                    assertEquals(paused.downlink.written, full.downlink.written)
                    assertTrue(full.downlink.peakQueued <= SecureRelayFixture.config.payloadCapacity / 2)
                    assertNull(receiver.poll())
                    RelayTestSockets.conserved(full)

                    relay.setPaused(RelayDirection.DOWNLINK, false)
                    RelayTestSockets.await { client.usage.takeIf { it.retainedMessages == 1 } }
                    assertEquals(OfferResult.WOULD_BLOCK, receiver.send(BARRIER))
                    SecureRelayFixture.receive(receiver, first)
                    SecureRelayFixture.send(receiver, BARRIER)
                    SecureRelayFixture.receive(sender, BARRIER)

                    SecureRelayFixture.send(sender, BARRIER)
                    SecureRelayFixture.receive(receiver, BARRIER)
                    assertNull(receiver.poll())
                    val live = RelayTestSockets.await { relay.snapshot().takeIf { it.uplink.queued + it.downlink.queued == 0L } }
                    assertEquals(1, live.active)
                    assertEquals(0, live.downlink.abandoned + live.uplink.abandoned)
                    receiver.requestClose()
                    assertEquals(1000, SecureRelayFixture.closed(receiver))
                    assertEquals(1000, SecureRelayFixture.closed(sender))
                    val done = RelayTestSockets.await { relay.snapshot().takeIf { it.active == 0 } }
                    assertEquals(0, done.downlink.queued + done.uplink.queued)
                    // Both WS close frames arrived. A transport may then close before trailing opaque TLS bytes can be written.
                    val abandoned = done.downlink.abandoned + done.uplink.abandoned
                    if (abandoned > 0) assertEquals(RelayClosure.SOCKET_FAILURE, done.lastClosure)
                    assertTrue(done.downlink.written > first.size && done.uplink.written > BARRIER.size)
                    assertEquals(SocketUsage(0, 0, 0), client.usage)
                    RelayTestSockets.conserved(done)
                    println("relay-wss-close reason=${done.lastClosure} trailingAbandoned=$abandoned")
                    println("relay-wss clearBytes=${first.size} upWritten=${done.uplink.written} downWritten=${done.downlink.written}")
                }
            }
        }
    }

    @Test
    fun transparentFixtureDoesNotOverrideTheTlsHostname() {
        SecureRelayFixture.server().use { server ->
            SecureRelayFixture.relay(server).use { relay ->
                SecureRelayFixture.client().use { client ->
                    // This local identity includes localhost, not the numeric IPv4 address.
                    val wrong = URI("wss://127.0.0.1:${relay.port}${JvmWebSocketServer.PATH}")
                    val error = assertFailsWith<ExecutionException> {
                        client.connect(wrong).get(RelayTestSockets.WAIT_SECONDS, TimeUnit.SECONDS)
                    }
                    val causes = generateSequence(error.cause) { it.cause }
                    assertTrue(causes.any { it is SSLException }, "Wrong-host connection must fail in TLS.")
                    assertNull(server.pollAccepted())
                    assertEquals(SocketUsage(0, 0, 0), client.usage)
                }
            }
        }
    }

    private companion object {

        private val BARRIER = byteArrayOf(91, 42, -1, 0)
    }
}
