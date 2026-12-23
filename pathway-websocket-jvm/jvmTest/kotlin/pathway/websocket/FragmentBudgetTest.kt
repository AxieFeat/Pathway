package pathway.websocket

import java.net.http.HttpClient
import java.net.http.WebSocket
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds

internal class FragmentBudgetTest {

    @Test
    fun partLimitCountsEmptyPartsAndRejectsAnUnpublishedPrefix() {
        val options = LoopbackFixtures.options.copy(maxParts = ALLOWED_PARTS)
        JvmWebSocketServer.listenLoopback(options).use { server ->
            HttpClient.newHttpClient().use { client ->
                val observation = ObservedSocket()
                val raw = LoopbackFixtures.raw(client, server.port, observation)
                val receiver = LoopbackFixtures.awaitValue(server::pollAccepted)

                part(raw, FIRST)
                part(raw, byteArrayOf())
                part(raw, SECOND, isLast = true)
                assertEquals(POLICY, observation.status())
                assertEquals(POLICY, LoopbackFixtures.status(receiver))
                assertNull(receiver.poll())
                assertEquals(SocketUsage(0, 0, 0), server.usage)
            }
        }
    }

    @Test
    fun unfinishedMessageTimesOutWithoutAnotherFrameOrApplicationTick() {
        val options = LoopbackFixtures.options.copy(assemblyTimeout = FRAGMENT_DEADLINE)
        JvmWebSocketServer.listenLoopback(options).use { server ->
            HttpClient.newHttpClient().use { client ->
                val observation = ObservedSocket()
                val raw = LoopbackFixtures.raw(client, server.port, observation)
                val receiver = LoopbackFixtures.awaitValue(server::pollAccepted)

                part(raw, FIRST)
                LoopbackFixtures.awaitValue { server.usage.takeIf { usage -> usage.assemblyBytes > 0 } }
                assertEquals(POLICY, observation.status())
                assertEquals(POLICY, LoopbackFixtures.status(receiver))
                assertEquals(SocketUsage(0, 0, 0), server.usage)
            }
        }
    }

    @Test
    fun twoIncompleteMessagesCannotExceedTheSharedAssemblyCeiling() {
        val limit = LoopbackFixtures.MESSAGE_LIMIT.toLong()
        val options = LoopbackFixtures.options.copy(maxBytes = limit)
        JvmWebSocketServer.listenLoopback(options).use { server ->
            HttpClient.newHttpClient().use { client ->
                val first = LoopbackFixtures.raw(client, server.port, ObservedSocket())
                val firstPeer = LoopbackFixtures.awaitValue(server::pollAccepted)
                val otherObservation = ObservedSocket()
                val other = LoopbackFixtures.raw(client, server.port, otherObservation)
                val otherPeer = LoopbackFixtures.awaitValue(server::pollAccepted)

                part(first, FIRST)
                LoopbackFixtures.awaitValue { server.usage.takeIf { usage -> usage.assemblyBytes == limit } }
                part(other, SECOND)
                assertEquals(BUSY, otherObservation.status())
                assertEquals(BUSY, LoopbackFixtures.status(otherPeer))
                assertEquals(limit, server.usage.assemblyBytes)

                part(first, SECOND, isLast = true)
                assertContentEquals(FIRST + SECOND, LoopbackFixtures.awaitValue(firstPeer::poll))
                assertEquals(0L, server.usage.assemblyBytes)
                firstPeer.cancel()
            }
        }
    }

    private fun part(socket: WebSocket, bytes: ByteArray, isLast: Boolean = false) {
        socket.sendBinary(ByteBuffer.wrap(bytes), isLast).get(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS)
    }

    private companion object {

        private const val ALLOWED_PARTS = 2
        private const val POLICY = 1008
        private const val BUSY = 1013
        private val FRAGMENT_DEADLINE = 450.milliseconds
        private val FIRST = byteArrayOf(1)
        private val SECOND = byteArrayOf(2)
    }
}
