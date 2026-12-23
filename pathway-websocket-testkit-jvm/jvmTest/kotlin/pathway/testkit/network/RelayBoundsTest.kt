package pathway.testkit.network

import java.net.InetAddress
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.nanoseconds

internal class RelayBoundsTest {

    @Test
    fun onlyResolvedLoopbackWithANonzeroPortIsAccepted() {
        val documentationAddress = InetAddress.getByAddress(byteArrayOf(192.toByte(), 0, 2, 1))
        val denied = listOf(
            InetSocketAddress(documentationAddress, 9),
            InetSocketAddress.createUnresolved("localhost", 9),
            InetSocketAddress(9),
            RelayTestSockets.address(0),
        )

        for (target in denied) {
            assertFailsWith<IllegalArgumentException> { TcpFaultRelay.open(target) }
        }
    }

    @Test
    fun storageTimeAndRateBoundsRejectInvalidConfigurations() {
        assertFailsWith<IllegalArgumentException> { RelayConfig(maxConnections = 0) }
        assertFailsWith<IllegalArgumentException> { RelayConfig(chunkBytes = 0) }
        assertFailsWith<IllegalArgumentException> { RelayConfig(slotsPerDirection = Int.MAX_VALUE) }
        assertFailsWith<IllegalArgumentException> { RelayConfig(maxConnections = 16, chunkBytes = 16_384, slotsPerDirection = 128) }
        assertFailsWith<IllegalArgumentException> { RelayConfig(connectTimeout = Duration.INFINITE) }
        assertFailsWith<IllegalArgumentException> { RelayConfig(maxConnectionAge = Duration.ZERO) }
        assertFailsWith<IllegalArgumentException> { RelayShape(variation = 1.milliseconds) }
        assertFailsWith<IllegalArgumentException> { RelayShape(bytesPerSecond = 0) }
        assertFailsWith<IllegalArgumentException> { RelayShape(phase = 4) }
    }

    @Test
    fun jitterPhaseAndFractionalByteIntervalsAreReproducible() {
        val shape = RelayShape(10.nanoseconds, 3.nanoseconds, 3, 0)
        val repeated = (0L until 8L).map(shape::delayAt)
        assertEquals(listOf(7L, 10L, 13L, 10L, 7L, 10L, 13L, 10L), repeated)
        assertEquals(listOf(13L, 10L, 7L, 10L), (0L until 4L).map(shape.copy(phase = 2)::delayAt))
        assertEquals(333_333_334L, shape.spacingAfter(1))
        assertEquals(1_000_000_000L, shape.spacingAfter(3))
        assertEquals(0L, RelayShape().spacingAfter(16_384))
    }
}
