package pathway.websocket.reconnect

import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.atomic.AtomicInteger
import pathway.session.OfferResult
import pathway.websocket.SocketPeer

internal class ObservedPeer : SocketPeer {

    val cancellations = AtomicInteger()
    private val ended = CompletableFuture<Int>()
    override val termination: CompletionStage<Int> = ended.minimalCompletionStage()

    override fun send(payload: ByteArray): OfferResult = error("Recovery must not send application bytes.")

    override fun poll(): ByteArray? = null

    override fun requestClose() {
        ended.complete(1000)
    }

    override fun cancel() {
        cancellations.incrementAndGet()
        ended.complete(1006)
    }
}
