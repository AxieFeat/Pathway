package pathway.websocket

import java.net.http.HttpClient
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import pathway.session.SessionLimits

internal class FullMessageTest {

    @Test
    fun anOrdinaryPingDoesNotHideTheFollowingMaximumSizedMessage() {
        val options = SocketOptions(session = SessionLimits(maxAge = 8.seconds))
        val payload = ByteArray(SessionLimits.MAX_MESSAGE_BYTES) { index -> (index % PERIOD).toByte() }
        JvmWebSocketServer.listenLoopback(options).use { server ->
            HttpClient.newHttpClient().use { client ->
                val observation = ObservedSocket()
                val raw = LoopbackFixtures.raw(client, server.port, observation)
                val receiver = LoopbackFixtures.awaitValue(server::pollAccepted)

                raw.sendPing(ByteBuffer.wrap(PING)).get(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS)
                assertContentEquals(PING, observation.receivedPong())
                raw.sendBinary(ByteBuffer.wrap(payload), true).get(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS)
                assertContentEquals(payload, LoopbackFixtures.awaitValue(receiver::poll))
                receiver.cancel()
                assertEquals(SocketUsage(0, 0, 0), server.usage)
            }
        }
    }

    private companion object {

        private const val PERIOD = 251
        private val PING = byteArrayOf(1)
    }
}
