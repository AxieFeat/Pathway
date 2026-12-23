package pathway.websocket.reconnect

import java.net.URI
import java.util.concurrent.CompletableFuture
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertNotNull
import pathway.websocket.JvmWebSocketClient
import pathway.websocket.SocketPeer
import pathway.websocket.SocketUsage

internal class ControlledDialer : JvmWebSocketClient {

    private val issued = LinkedBlockingQueue<DelayedResult>(16)
    val calls = AtomicInteger()

    val target = URI("wss://localhost/session")
    override val usage = SocketUsage(0, 0, 0)

    override fun connect(uri: URI): CompletableFuture<SocketPeer> {
        val next = DelayedResult()
        calls.incrementAndGet()
        check(issued.offer(next))

        return next
    }

    fun next(): DelayedResult = assertNotNull(issued.poll(4, TimeUnit.SECONDS))

    override fun close() {
        issued.clear()
    }

    internal class DelayedResult : CompletableFuture<SocketPeer>() {

        val cancellations = AtomicInteger()

        override fun cancel(mayInterruptIfRunning: Boolean): Boolean {
            cancellations.incrementAndGet()
            // Deliberately model a platform callback which can still deliver a peer after cancellation.
            return false
        }
    }
}
