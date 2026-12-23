package pathway.websocket

import java.io.ByteArrayOutputStream
import java.net.http.WebSocket
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage

internal class ForkedReceiver(private val maximum: Int) : WebSocket.Listener {

    val result = CompletableFuture<ByteArray>()
    private val received = ByteArrayOutputStream()

    override fun onOpen(webSocket: WebSocket) {
        webSocket.request(1)
    }

    override fun onBinary(webSocket: WebSocket, data: ByteBuffer, last: Boolean): CompletionStage<*> {
        check(data.remaining() <= maximum - received.size()) { UNEXPECTED }
        val bytes = ByteArray(data.remaining())
        data.get(bytes)
        received.write(bytes)
        if (last) result.complete(received.toByteArray())

        webSocket.request(1)

        return CompletableFuture.completedFuture(null)
    }

    override fun onError(webSocket: WebSocket, error: Throwable) {
        result.completeExceptionally(error)
    }

    private companion object {

        private const val UNEXPECTED = "The remote reply exceeds the agreed fixture size."
    }
}
