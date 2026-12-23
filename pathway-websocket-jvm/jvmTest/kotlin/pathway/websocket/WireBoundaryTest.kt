package pathway.websocket

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.ByteBuffer
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class WireBoundaryTest {

    @Test
    fun textIsRejectedWithTheStandardUnsupportedDataStatus() {
        JvmWebSocketServer.listenLoopback(LoopbackFixtures.options).use { server ->
            HttpClient.newHttpClient().use { client ->
                val observation = ObservedSocket()
                val raw = LoopbackFixtures.raw(client, server.port, observation)
                val admitted = LoopbackFixtures.awaitValue(server::pollAccepted)
                raw.sendText(TEXT, true).get(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS)

                assertEquals(LoopbackFixtures.UNSUPPORTED_TEXT, observation.status())
                assertEquals(LoopbackFixtures.UNSUPPORTED_TEXT, LoopbackFixtures.status(admitted))
                assertEquals(SocketUsage(0, 0, 0), server.usage)
                assertNull(admitted.poll())
            }
        }
    }

    @Test
    fun permittedFragmentsReassembleOnceAndAggregateOversizeCloses() {
        val half = ByteArray(LoopbackFixtures.MESSAGE_LIMIT / 2) { offset -> offset.toByte() }
        JvmWebSocketServer.listenLoopback(LoopbackFixtures.options).use { server ->
            HttpClient.newHttpClient().use { client ->
                val observation = ObservedSocket()
                val raw = LoopbackFixtures.raw(client, server.port, observation)
                val receiver = LoopbackFixtures.awaitValue(server::pollAccepted)
                raw.sendBinary(ByteBuffer.wrap(half), false).get(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS)
                raw.sendBinary(ByteBuffer.wrap(half), true).get(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS)
                assertContentEquals(half + half, LoopbackFixtures.awaitValue(receiver::poll))

                raw.sendBinary(ByteBuffer.wrap(half), false).get(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS)
                raw.sendBinary(ByteBuffer.wrap(half + 1.toByte()), true).get(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS)
                assertEquals(LoopbackFixtures.OVERSIZE, observation.status())
                assertEquals(LoopbackFixtures.OVERSIZE, LoopbackFixtures.status(receiver))
                assertEquals(SocketUsage(0, 0, 0), server.usage)
            }
        }
    }

    @Test
    fun aSlowConsumerUsesOneIngressSlotWithoutLosingFifoMessages() {
        JvmWebSocketServer.listenLoopback(LoopbackFixtures.options).use { server ->
            HttpClient.newHttpClient().use { client ->
                val raw = LoopbackFixtures.raw(client, server.port, ObservedSocket())
                val receiver = LoopbackFixtures.awaitValue(server::pollAccepted)
                repeat(QUEUED_MESSAGES) { index ->
                    raw.sendBinary(ByteBuffer.wrap(byteArrayOf(index.toByte())), true).get(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS)
                }

                LoopbackFixtures.awaitValue { server.usage.takeIf { usage -> usage.retainedMessages == 1 } }
                assertEquals(1L, server.usage.retainedBytes)
                repeat(QUEUED_MESSAGES) { index ->
                    assertContentEquals(byteArrayOf(index.toByte()), LoopbackFixtures.awaitValue(receiver::poll))
                }
                receiver.cancel()
                assertEquals(SocketUsage(0, 0, 0), server.usage)
            }
        }
    }

    @Test
    fun anOrdinaryHttpRequestCannotIntroduceAnUnupgradedPeer() {
        JvmWebSocketServer.listenLoopback(LoopbackFixtures.options).use { server ->
            HttpClient.newHttpClient().use { client ->
                val local = LoopbackFixtures.uri(server.port).toString().replaceFirst("ws:", "http:")
                val request = HttpRequest.newBuilder(java.net.URI(local)).GET().build()
                val response = client.send(request, HttpResponse.BodyHandlers.discarding())

                assertTrue(response.statusCode() in REJECTED_HTTP)
                assertNull(server.pollAccepted())
                assertEquals(SocketUsage(0, 0, 0), server.usage)
            }
        }
    }

    @Test
    fun anHttpRedirectCannotSelectAnotherWebSocketEndpoint() {
        val listener = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val redirected = AtomicInteger()
        listener.createContext(JvmWebSocketServer.PATH) { exchange ->
            exchange.use { response ->
                response.responseHeaders.add("Location", REDIRECTED_PATH)
                response.sendResponseHeaders(REDIRECT, NO_BODY)
            }
        }
        listener.createContext(REDIRECTED_PATH) { exchange ->
            redirected.incrementAndGet()
            exchange.use { it.sendResponseHeaders(NOT_FOUND, NO_BODY) }
        }

        try {
            listener.start()
            JvmWebSocketClient.open(LoopbackFixtures.options).use { client ->
                assertFailsWith<ExecutionException> {
                    client.connect(LoopbackFixtures.uri(listener.address.port)).get(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS)
                }
                assertEquals(0, redirected.get())
                assertEquals(SocketUsage(0, 0, 0), client.usage)
            }
        } finally {
            listener.stop(0)
        }
    }

    private companion object {

        private const val REDIRECT = 307
        private const val NOT_FOUND = 404
        private const val NO_BODY = -1L
        private const val REDIRECTED_PATH = "/next"
        private const val TEXT = "not binary"
        private const val QUEUED_MESSAGES = 12
        private val REJECTED_HTTP = 400..499
    }
}
