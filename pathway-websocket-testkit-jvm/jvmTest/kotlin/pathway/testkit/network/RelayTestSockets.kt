package pathway.testkit.network

import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

internal object RelayTestSockets {

    const val WAIT_SECONDS = 12L
    const val IO_TIMEOUT = 8_000
    private const val POLL_MILLIS = 2L

    fun address(port: Int): InetSocketAddress = InetSocketAddress("127.0.0.1", port)

    fun listener(): ServerSocket = ServerSocket().apply {
        bind(address(0))
        soTimeout = IO_TIMEOUT
    }

    fun dial(port: Int): Socket = Socket().apply {
        connect(address(port), IO_TIMEOUT)
        soTimeout = IO_TIMEOUT
        tcpNoDelay = true
    }

    fun accept(listener: ServerSocket): Socket = listener.accept().apply {
        soTimeout = IO_TIMEOUT
        tcpNoDelay = true
    }

    fun <T : Any> await(sample: () -> T?): T {
        val start = System.nanoTime()
        while (System.nanoTime() - start < TimeUnit.SECONDS.toNanos(WAIT_SECONDS)) {
            val result = sample()
            if (result != null) return result

            Thread.sleep(POLL_MILLIS)
        }

        return assertNotNull(sample(), "Local fixture did not reach the expected state before its deadline.")
    }

    fun requireEnd(socket: Socket) {
        try {
            assertEquals(-1, socket.getInputStream().read())
        } catch (_: SocketException) {
            // A whole-pair outage can surface as FIN or connection reset depending on queued OS bytes.
        }
    }

    fun conserved(sample: RelaySnapshot) {
        assertEquals(sample.opened, sample.closed + sample.active)
        for (flow in listOf(sample.uplink, sample.downlink)) {
            assertEquals(flow.read, flow.written + flow.queued + flow.abandoned)
            assertEquals(flow.queued == 0L, flow.occupiedSlots == 0)
        }
    }
}
