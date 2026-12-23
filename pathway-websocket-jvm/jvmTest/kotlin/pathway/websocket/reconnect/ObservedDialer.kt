package pathway.websocket.reconnect

import java.net.URI
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicInteger
import pathway.websocket.JvmWebSocketClient
import pathway.websocket.SocketPeer

internal class ObservedDialer(private val delegate: JvmWebSocketClient) : JvmWebSocketClient by delegate {

    val count = AtomicInteger()
    val firstFailure = CompletableFuture<Throwable>()

    override fun connect(uri: URI): CompletableFuture<SocketPeer> {
        count.incrementAndGet()
        val pending = delegate.connect(uri)
        pending.whenComplete { _, failure -> if (failure != null) firstFailure.complete(failure) }

        return pending
    }
}
