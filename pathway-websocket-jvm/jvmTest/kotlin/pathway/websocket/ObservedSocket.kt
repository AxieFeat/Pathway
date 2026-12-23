package pathway.websocket

import java.net.http.WebSocket
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.TimeUnit

internal class ObservedSocket : WebSocket.Listener {

    private val ending = CompletableFuture<Int>()
    private val pong = CompletableFuture<ByteArray>()

    override fun onOpen(webSocket: WebSocket) {
        webSocket.request(1)
    }

    override fun onPong(webSocket: WebSocket, message: ByteBuffer): CompletionStage<*> {
        val bytes = ByteArray(message.remaining())
        message.get(bytes)
        pong.complete(bytes)
        webSocket.request(1)

        return CompletableFuture.completedFuture(null)
    }

    override fun onClose(webSocket: WebSocket, statusCode: Int, reason: String): CompletionStage<*> {
        ending.complete(statusCode)

        return CompletableFuture.completedFuture(null)
    }

    override fun onError(webSocket: WebSocket, error: Throwable) {
        ending.completeExceptionally(error)
    }

    fun receivedPong(): ByteArray = pong.get(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS)

    fun status(): Int = ending.get(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS)
}
