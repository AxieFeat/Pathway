package pathway.websocket.reconnect

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URI
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import pathway.session.reconnect.ReconnectFailure
import pathway.session.reconnect.ReconnectStop
import pathway.websocket.JvmWebSocketClient
import pathway.websocket.LoopbackFixtures
import pathway.websocket.SocketUsage

internal class PendingSecureReconnectTest {

    @Test
    fun cancelDuringARealPendingTlsConnectClosesTheSocketWithoutAnotherAttempt() {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { listener ->
            listener.soTimeout = IO_TIMEOUT
            JvmWebSocketClient.open(LoopbackFixtures.options).use { client ->
                val observed = ObservedDialer(client)
                JvmReconnectController(observed, URI("wss://localhost:${listener.localPort}/session")).use { controller ->
                    val ticket = controller.recoverAfter(1006)
                    listener.accept().use { held ->
                        assertFailsWith<IllegalStateException> { controller.open() }
                        ticket.cancel()
                        ticket.cancel()
                        val failure = assertFailsWith<ExecutionException> { ticket.connection.toCompletableFuture().get(WAIT, TimeUnit.SECONDS) }
                        assertIs<CancellationException>(failure.cause)
                        assertEnded(held)
                    }
                    assertEquals(SocketUsage(0, 0, 0), client.usage)
                    assertEquals(1, observed.count.get())
                    val denied = controller.recoverAfter(1008)
                    val error = assertFailsWith<ExecutionException> { denied.connection.toCompletableFuture().get(WAIT, TimeUnit.SECONDS) }
                    val permanent = assertIs<ReconnectException>(error.cause)
                    assertEquals(ReconnectStop.PERMANENT_FAILURE, permanent.reason)
                    assertEquals(ReconnectFailure.PROTOCOL, permanent.failure)
                    assertEquals(0, permanent.attempts)
                    assertEquals(1, observed.count.get())
                }
            }
        }
    }

    private fun assertEnded(socket: Socket) {
        socket.soTimeout = IO_TIMEOUT
        val input = socket.getInputStream()
        val bytes = ByteArray(READ_CHUNK)
        var total = 0
        try {
            while (total < READ_LIMIT) {
                val count = input.read(bytes)
                if (count < 0) return
                total += count
            }
        } catch (_: SocketException) {
            return
        }
        assertTrue(false, "The local pending TLS socket continued to supply bytes after cancellation.")
    }

    private companion object {

        private const val WAIT = 8L
        private const val IO_TIMEOUT = 4_000
        private const val READ_CHUNK = 512
        private const val READ_LIMIT = 16_384
    }
}
