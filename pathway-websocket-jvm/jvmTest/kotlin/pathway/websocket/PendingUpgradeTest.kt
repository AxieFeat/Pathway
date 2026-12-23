package pathway.websocket

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

internal class PendingUpgradeTest {

    @Test
    fun cancellingAnUnfinishedUpgradeClosesItsAdmissionAndAllowsAnother() {
        val options = LoopbackFixtures.options.copy(maxConnections = 1)
        JvmWebSocketServer.listenLoopback(LoopbackFixtures.options).use { server ->
            JvmWebSocketClient.open(options).use { client ->
                holdingUpgrade().use { listener ->
                    val pending = client.connect(LoopbackFixtures.uri(listener.localPort))
                    listener.accept().use { held ->
                        assertEquals(1, client.usage.connections)
                        assertTrue(pending.cancel(true))
                        assertTrue(pending.isCancelled)
                        assertEquals(SocketUsage(0, 0, 0), client.usage)
                        assertSocketEnded(held)
                    }
                }

                val next = LoopbackFixtures.open(client, server.port)
                next.cancel()
                assertEquals(SocketUsage(0, 0, 0), client.usage)
            }
        }
    }

    @Test
    fun anUnansweredUpgradeCannotOccupyAnAdmissionForever() {
        val options = LoopbackFixtures.options.copy(connectTimeout = HANDSHAKE_TIMEOUT)
        holdingUpgrade().use { listener ->
            JvmWebSocketClient.open(options).use { client ->
                val pending = client.connect(LoopbackFixtures.uri(listener.localPort))
                listener.accept().use { held ->
                    assertFailsWith<ExecutionException> { pending.get(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS) }
                    assertEquals(SocketUsage(0, 0, 0), client.usage)
                    assertSocketEnded(held)
                }
            }
        }
    }

    private fun assertSocketEnded(socket: Socket) {
        socket.soTimeout = SOCKET_END_MILLIS
        val input = socket.getInputStream()
        val block = ByteArray(READ_CHUNK)
        var consumed = 0

        try {
            while (consumed < MAX_UPGRADE_BYTES) {
                val count = input.read(block)
                if (count < 0) return
                consumed += count
            }
        } catch (_: SocketException) {
            // An abortive close may reset the TCP connection instead of ending input normally.
            return
        }

        error("Unexpected data on the held HTTP upgrade.")
    }

    private fun holdingUpgrade(): ServerSocket {
        val socket = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        socket.soTimeout = TimeUnit.SECONDS.toMillis(LoopbackFixtures.WAIT_SECONDS).toInt()

        return socket
    }

    private companion object {

        private const val SOCKET_END_MILLIS = 3_000
        private const val READ_CHUNK = 512
        private const val MAX_UPGRADE_BYTES = 16_384
        private val HANDSHAKE_TIMEOUT = 800.milliseconds
    }
}
