package pathway.testkit.network

import java.net.SocketTimeoutException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

internal class RelayStreamTest {

    @Test
    fun aFullPausedDirectionDoesNotBlockReverseDataAndFinFollowsAllBufferedBytes() {
        val config = RelayConfig(maxConnections = 1, chunkBytes = CHUNK, slotsPerDirection = SLOTS)
        RelayTestSockets.listener().use { listener ->
            TcpFaultRelay.open(RelayTestSockets.address(listener.localPort), config).use { relay ->
                relay.setPaused(RelayDirection.UPLINK, true)
                RelayTestSockets.dial(relay.port).use { client ->
                    RelayTestSockets.accept(listener).use { backend ->
                        val sent = ByteArray(16_384) { index -> (index * 17).toByte() }
                        client.getOutputStream().write(sent)
                        client.shutdownOutput()
                        val full = RelayTestSockets.await { relay.snapshot().takeIf { it.uplink.occupiedSlots == SLOTS } }
                        assertEquals(0, full.uplink.written)
                        assertTrue(full.uplink.peakQueued <= config.payloadCapacity / 2)
                        RelayTestSockets.conserved(full)

                        backend.getOutputStream().write(REVERSE)
                        assertContentEquals(REVERSE, client.getInputStream().readNBytes(REVERSE.size))
                        backend.soTimeout = 100
                        assertFailsWith<SocketTimeoutException> { backend.getInputStream().read() }
                        backend.soTimeout = RelayTestSockets.IO_TIMEOUT
                        assertEquals(full.uplink, relay.snapshot().uplink)

                        relay.setPaused(RelayDirection.UPLINK, false)
                        assertContentEquals(sent, backend.getInputStream().readNBytes(sent.size))
                        assertEquals(-1, backend.getInputStream().read())
                        backend.getOutputStream().write(REVERSE)
                        backend.shutdownOutput()
                        assertContentEquals(REVERSE, client.getInputStream().readNBytes(REVERSE.size))
                        assertEquals(-1, client.getInputStream().read())

                        val done = RelayTestSockets.await { relay.snapshot().takeIf { it.active == 0 } }
                        assertEquals(RelayClosure.DRAINED, done.lastClosure)
                        assertEquals(sent.size.toLong(), done.uplink.written)
                        assertEquals(2L * REVERSE.size, done.downlink.written)
                        assertEquals(0, done.uplink.abandoned + done.downlink.abandoned)
                        RelayTestSockets.conserved(done)
                    }
                }
            }
        }
    }

    @Test
    fun aggregateLimitsRejectExtraConnectionsAndDropOnlyWholePairsOnOutage() {
        val config = RelayConfig(maxConnections = 2, chunkBytes = CHUNK, slotsPerDirection = SLOTS)
        RelayTestSockets.listener().use { listener ->
            TcpFaultRelay.open(RelayTestSockets.address(listener.localPort), config).use { relay ->
                relay.setPaused(RelayDirection.UPLINK, true)
                RelayTestSockets.dial(relay.port).use { first ->
                    RelayTestSockets.dial(relay.port).use { second ->
                        first.getOutputStream().write(ByteArray(CHUNK * SLOTS * 4))
                        second.getOutputStream().write(ByteArray(CHUNK * SLOTS * 4))
                        val full = RelayTestSockets.await { relay.snapshot().takeIf { it.uplink.occupiedSlots == SLOTS * 2 } }
                        assertTrue(full.uplink.queued in 1..config.payloadCapacity / 2L)
                        assertEquals(2, full.peakActive)
                        assertEquals(0, full.uplink.written)

                        RelayTestSockets.dial(relay.port).use(RelayTestSockets::requireEnd)
                        relay.setOutage(true)
                        val outage = relay.snapshot()
                        assertEquals(RelayClosure.OUTAGE, outage.lastClosure)
                        assertEquals(0, outage.active)
                        assertEquals(full.uplink.queued, outage.uplink.abandoned)
                        assertEquals(0, outage.uplink.queued)
                        RelayTestSockets.conserved(outage)

                        RelayTestSockets.dial(relay.port).use(RelayTestSockets::requireEnd)
                        assertEquals(2, relay.snapshot().rejected)
                        relay.setPaused(RelayDirection.UPLINK, false)
                        relay.setOutage(false)
                    }
                }
                RelayTestSockets.dial(relay.port).use {
                    val fresh = RelayTestSockets.await { relay.snapshot().takeIf { it.opened == 3L } }
                    assertEquals(1, fresh.active)
                }
            }
        }
    }

    @Test
    fun aStalledHalfOpenPipeExpiresAndPermanentShutdownRefundsEverySlot() {
        val config = RelayConfig(maxConnections = 1, chunkBytes = CHUNK, slotsPerDirection = SLOTS, maxConnectionAge = 1_200.milliseconds)
        RelayTestSockets.listener().use { listener ->
            val relay = TcpFaultRelay.open(RelayTestSockets.address(listener.localPort), config)
            relay.use {
                relay.setPaused(RelayDirection.UPLINK, true)
                RelayTestSockets.dial(relay.port).use { client ->
                    RelayTestSockets.accept(listener).use { backend ->
                        client.getOutputStream().write(REVERSE)
                        client.shutdownOutput()
                        RelayTestSockets.await { relay.snapshot().takeIf { it.uplink.queued > 0 } }
                        val final = RelayTestSockets.await { relay.snapshot().takeIf { it.expired == 1L } }
                        assertEquals(RelayClosure.DEADLINE, final.lastClosure)
                        assertEquals(0, final.active)
                        assertEquals(REVERSE.size.toLong(), final.uplink.abandoned)
                        RelayTestSockets.requireEnd(backend)
                        RelayTestSockets.requireEnd(client)
                        RelayTestSockets.conserved(final)
                    }
                }
            }
            relay.close()
            assertTrue(relay.snapshot().stopped)
            assertFailsWith<IllegalStateException> { relay.setOutage(false) }
            assertFailsWith<IllegalStateException> { relay.setPaused(RelayDirection.DOWNLINK, false) }
        }
    }

    private companion object {

        private const val CHUNK = 256
        private const val SLOTS = 4
        private val REVERSE = byteArrayOf(72, 0, -1, 21)
    }
}
