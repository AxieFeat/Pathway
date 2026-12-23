package pathway.testkit.network

import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

internal class RelayTimingTest {

    @Test
    fun propagationDelayPipelinesWindowsInsteadOfSleepingOnceForEachChunk() {
        val config = RelayConfig(
            uplink = RelayShape(75.milliseconds),
            downlink = RelayShape(40.milliseconds),
            maxConnections = 1,
            chunkBytes = 256,
            slotsPerDirection = 128,
        )
        RelayTestSockets.listener().use { listener ->
            TcpFaultRelay.open(RelayTestSockets.address(listener.localPort), config).use { relay ->
                RelayTestSockets.dial(relay.port).use { client ->
                    RelayTestSockets.accept(listener).use { backend ->
                        val payload = ByteArray(16_384) { index -> (index * 13).toByte() }
                        val up = elapsedMillis(client, backend, payload)
                        val down = elapsedMillis(backend, client, payload)

                        assertTrue(up in 74..2_000, "64 pipelined windows with 75 ms one-way delay took ${up} ms.")
                        assertTrue(down in 39..2_000, "64 pipelined windows with 40 ms one-way delay took ${down} ms.")
                        println("relay-propagation bytes=${payload.size} windows=64 uplinkMs=$up downlinkMs=$down")
                    }
                }
            }
        }
    }

    @Test
    fun rateLimitsMeterBothDirectionsSeparatelyWithAtMostOneChunkOfBurst() {
        val config = RelayConfig(
            uplink = RelayShape(bytesPerSecond = 40_960),
            downlink = RelayShape(bytesPerSecond = 16_384),
            maxConnections = 1,
            chunkBytes = 256,
            slotsPerDirection = 64,
        )
        RelayTestSockets.listener().use { listener ->
            TcpFaultRelay.open(RelayTestSockets.address(listener.localPort), config).use { relay ->
                RelayTestSockets.dial(relay.port).use { client ->
                    RelayTestSockets.accept(listener).use { backend ->
                        val payload = ByteArray(8_192) { index -> (index * 7).toByte() }
                        val up = elapsedMillis(client, backend, payload)
                        val down = elapsedMillis(backend, client, payload)
                        val upFloor = (payload.size - config.chunkBytes) * 1_000L / 40_960
                        val downFloor = (payload.size - config.chunkBytes) * 1_000L / 16_384

                        assertTrue(up in (upFloor - 1)..2_500, "Uplink took ${up} ms; floor ${upFloor} ms before rounding.")
                        assertTrue(down in (downFloor - 1)..3_000, "Downlink took ${down} ms; floor ${downFloor} ms before rounding.")
                        println("relay-rate bytes=${payload.size} chunk=${config.chunkBytes} uplinkMs=$up downlinkMs=$down")
                        RelayTestSockets.conserved(relay.snapshot())
                    }
                }
            }
        }
    }

    private fun elapsedMillis(source: Socket, destination: Socket, payload: ByteArray): Long {
        val start = System.nanoTime()
        source.getOutputStream().write(payload)
        val received = destination.getInputStream().readNBytes(payload.size)
        val elapsed = System.nanoTime() - start
        assertContentEquals(payload, received)

        return TimeUnit.NANOSECONDS.toMillis(elapsed)
    }
}
