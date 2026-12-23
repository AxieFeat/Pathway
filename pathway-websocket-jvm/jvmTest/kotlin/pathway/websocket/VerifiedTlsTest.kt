package pathway.websocket

import java.net.InetSocketAddress
import java.net.URI
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLHandshakeException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import pathway.session.OfferResult

internal class VerifiedTlsTest {

    @Test
    fun wssAcceptsTheTrustedMatchingCertificateAndRejectsOtherTrustOrNames() {
        val fixture = TlsFixture.create()
        val address = InetSocketAddress(LOOPBACK, 0)
        JvmWebSocketServer.listenTls(address, fixture.serverContext, LoopbackFixtures.options).use { server ->
            val hostname = URI("wss://localhost:${server.port}${JvmWebSocketServer.PATH}")
            val wrongName = URI("wss://$LOOPBACK:${server.port}${JvmWebSocketServer.PATH}")

            JvmWebSocketClient.open(LoopbackFixtures.options).use { untrusted ->
                assertHandshakeFailure(untrusted, hostname)
            }
            JvmWebSocketClient.open(LoopbackFixtures.options, fixture.trust).use { client ->
                assertHandshakeFailure(client, wrongName)
                val sender = client.connect(hostname).get(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS)
                val receiver = LoopbackFixtures.awaitValue(server::pollAccepted)
                assertEquals(OfferResult.ACCEPTED, sender.send(PAYLOAD))
                val bytes = LoopbackFixtures.awaitValue(receiver::poll)
                assertContentEquals(PAYLOAD, bytes)
                assertEquals(OfferResult.ACCEPTED, receiver.send(bytes))
                assertContentEquals(PAYLOAD, LoopbackFixtures.awaitValue(sender::poll))

                sender.requestClose()
                assertEquals(LoopbackFixtures.NORMAL_CLOSE, LoopbackFixtures.status(sender))
                assertEquals(LoopbackFixtures.NORMAL_CLOSE, LoopbackFixtures.status(receiver))
            }
        }
    }

    private fun assertHandshakeFailure(client: JvmWebSocketClient, uri: URI) {
        val failure = assertFailsWith<ExecutionException> {
            client.connect(uri).get(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS)
        }

        assertTrue(generateSequence<Throwable>(failure) { cause -> cause.cause }.any { cause -> cause is SSLHandshakeException }, failure.toString())
        assertEquals(SocketUsage(0, 0, 0), client.usage)
    }

    private companion object {

        private const val LOOPBACK = "127.0.0.1"
        private val PAYLOAD = byteArrayOf(0, -1, 0x7f)
    }
}
