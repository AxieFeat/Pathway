package pathway.websocket

import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.util.concurrent.TimeUnit
import kotlin.test.assertNotNull
import kotlin.time.Duration.Companion.seconds
import pathway.session.SessionLimits

internal object LoopbackFixtures {

    const val WAIT_SECONDS = 12L
    const val MESSAGE_LIMIT = 64
    const val NORMAL_CLOSE = 1000
    const val ABNORMAL_CLOSE = 1006
    const val UNSUPPORTED_TEXT = 1003
    const val OVERSIZE = 1009
    const val PEERS = 4
    const val GROUP_BYTES = 512L

    val options = SocketOptions(
        session = SessionLimits(MESSAGE_LIMIT, MESSAGE_LIMIT, MESSAGE_LIMIT, messagesPerDirection = 1, maxAge = 8.seconds, closeGrace = 2.seconds),
        maxConnections = PEERS,
        maxBytes = GROUP_BYTES,
        maxMessages = PEERS,
        connectTimeout = 5.seconds,
    )

    fun uri(port: Int, path: String = JvmWebSocketServer.PATH): URI = URI("ws://127.0.0.1:$port$path")

    fun open(client: JvmWebSocketClient, port: Int): SocketPeer {
        return client.connect(uri(port)).get(WAIT_SECONDS, TimeUnit.SECONDS)
    }

    fun raw(client: HttpClient, port: Int, listener: WebSocket.Listener): WebSocket {
        return client.newWebSocketBuilder().buildAsync(uri(port), listener).get(WAIT_SECONDS, TimeUnit.SECONDS)
    }

    fun <T : Any> awaitValue(sample: () -> T?): T {
        val start = System.nanoTime()
        while (System.nanoTime() - start < TimeUnit.SECONDS.toNanos(WAIT_SECONDS)) {
            val value = sample()
            if (value != null) return value
            Thread.sleep(POLL_MILLIS)
        }

        return assertNotNull(sample(), TIMED_OUT)
    }

    fun status(peer: SocketPeer): Int = peer.termination.toCompletableFuture().get(WAIT_SECONDS, TimeUnit.SECONDS)

    private const val POLL_MILLIS = 2L
    private const val TIMED_OUT = "Loopback fixture did not become ready before its deadline."
}
