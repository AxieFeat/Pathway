package pathway.websocket

import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit

internal object ForkedClientProbe {

    private const val TIMEOUT_SECONDS = 12L
    private const val SUCCESS = "cross-process-echo-ok"
    private const val UNEXPECTED = "The remote process returned different bytes."
    private val FIXTURE = byteArrayOf(0, 1, -1, 0)

    @JvmStatic
    fun main(arguments: Array<String>) {
        val listener = ForkedReceiver(FIXTURE.size)

        HttpClient.newHttpClient().use { client ->
            val socket = client.newWebSocketBuilder().buildAsync(URI(arguments.single()), listener).get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            socket.sendBinary(ByteBuffer.wrap(FIXTURE), true).get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            check(FIXTURE.contentEquals(listener.result.get(TIMEOUT_SECONDS, TimeUnit.SECONDS))) { UNEXPECTED }
            socket.sendClose(WebSocket.NORMAL_CLOSURE, "").get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }
        System.out.print(SUCCESS)
    }
}
