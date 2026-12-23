package pathway.websocket

import java.net.URI
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import pathway.session.OfferResult

internal class LoopbackTransportTest {

    @Test
    fun fullDuplexMessagesAreDetachedAndEmptyIsNotEndOfStream() {
        JvmWebSocketServer.listenLoopback(LoopbackFixtures.options).use { server ->
            JvmWebSocketClient.open(LoopbackFixtures.options).use { client ->
                val sender = LoopbackFixtures.open(client, server.port)
                val receiver = LoopbackFixtures.awaitValue(server::pollAccepted)
                val input = byteArrayOf(FIRST, SECOND)
                assertFailsWith<IllegalArgumentException> { sender.send(ByteArray(LoopbackFixtures.MESSAGE_LIMIT + 1)) }

                assertEquals(OfferResult.ACCEPTED, sender.send(input))
                input.fill(0)
                val delivered = LoopbackFixtures.awaitValue(receiver::poll)
                assertContentEquals(byteArrayOf(FIRST, SECOND), delivered)
                assertEquals(OfferResult.ACCEPTED, receiver.send(delivered))
                delivered.fill(0)
                assertContentEquals(byteArrayOf(FIRST, SECOND), LoopbackFixtures.awaitValue(sender::poll))

                assertEquals(OfferResult.ACCEPTED, sender.send(byteArrayOf()))
                assertContentEquals(byteArrayOf(), LoopbackFixtures.awaitValue(receiver::poll))
                sender.requestClose()
                assertEquals(LoopbackFixtures.NORMAL_CLOSE, LoopbackFixtures.status(sender))
                assertEquals(LoopbackFixtures.NORMAL_CLOSE, LoopbackFixtures.status(receiver))
                assertEquals(SocketUsage(0, 0, 0), client.usage)
            }
        }
    }

    @Test
    fun localCancelAndFailedHandshakeRefundSlotsBeforeReconnect() {
        val options = LoopbackFixtures.options.copy(maxConnections = 1)
        JvmWebSocketServer.listenLoopback(LoopbackFixtures.options).use { server ->
            JvmWebSocketClient.open(options).use { client ->
                val uri = LoopbackFixtures.uri(server.port)
                assertFailsWith<ExecutionException> {
                    client.connect(LoopbackFixtures.uri(server.port, WRONG_ROUTE)).get(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS)
                }
                assertEquals(SocketUsage(0, 0, 0), client.usage)
                val first = LoopbackFixtures.open(client, server.port)
                LoopbackFixtures.awaitValue(server::pollAccepted)

                assertFailsWith<ExecutionException> { client.connect(uri).get(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS) }
                assertEquals(OfferResult.ACCEPTED, first.send(byteArrayOf(FIRST)))
                first.cancel()
                first.cancel()
                assertEquals(LoopbackFixtures.ABNORMAL_CLOSE, LoopbackFixtures.status(first))
                assertEquals(SocketUsage(0, 0, 0), client.usage)
                assertEquals(OfferResult.CLOSED, first.send(byteArrayOf(SECOND)))

                val next = LoopbackFixtures.open(client, server.port)
                assertEquals(1, client.usage.connections)
                next.cancel()
                assertNull(next.poll())
            }
        }
    }

    @Test
    fun cancellingOneOfTwoLinksToTheSameOriginPreservesTheOther() {
        val options = LoopbackFixtures.options.copy(maxConnections = 2)
        JvmWebSocketServer.listenLoopback(options).use { server ->
            JvmWebSocketClient.open(options).use { client ->
                val first = LoopbackFixtures.open(client, server.port)
                LoopbackFixtures.awaitValue(server::pollAccepted)
                val second = LoopbackFixtures.open(client, server.port)
                val kept = LoopbackFixtures.awaitValue(server::pollAccepted)

                first.cancel()
                assertEquals(1, client.usage.connections)
                assertEquals(OfferResult.ACCEPTED, second.send(byteArrayOf(SECOND)))
                assertContentEquals(byteArrayOf(SECOND), LoopbackFixtures.awaitValue(kept::poll))
                second.requestClose()
                assertEquals(LoopbackFixtures.NORMAL_CLOSE, LoopbackFixtures.status(kept))
                assertEquals(LoopbackFixtures.NORMAL_CLOSE, LoopbackFixtures.status(second))
                assertEquals(SocketUsage(0, 0, 0), client.usage)
            }
        }
    }

    @Test
    fun fullSharedLedgerRejectsAnOutgoingOfferWithoutTakingItsPayload() {
        val options = LoopbackFixtures.options.copy(maxMessages = 1)
        JvmWebSocketServer.listenLoopback(options).use { server ->
            JvmWebSocketClient.open(LoopbackFixtures.options).use { client ->
                val origin = LoopbackFixtures.open(client, server.port)
                val target = LoopbackFixtures.awaitValue(server::pollAccepted)
                assertEquals(OfferResult.ACCEPTED, origin.send(byteArrayOf(FIRST)))
                LoopbackFixtures.awaitValue { server.usage.takeIf { usage -> usage.retainedMessages == 1 } }

                val payload = byteArrayOf(FIRST)
                assertEquals(OfferResult.WOULD_BLOCK, target.send(payload))
                payload.fill(SECOND)
                assertContentEquals(byteArrayOf(FIRST), target.poll())
                assertEquals(OfferResult.ACCEPTED, target.send(payload))
                assertContentEquals(byteArrayOf(SECOND), LoopbackFixtures.awaitValue(origin::poll))
                target.cancel()
            }
        }
    }

    @Test
    fun unsafeAddressesAreRejectedWithoutResolvingThem() {
        JvmWebSocketClient.open(LoopbackFixtures.options).use { client ->
            assertFailsWith<IllegalArgumentException> { client.connect(URI("ws://example.invalid/session")) }
            assertFailsWith<IllegalArgumentException> { client.connect(URI("ws://ignored@127.0.0.1/session")) }
            assertFailsWith<IllegalArgumentException> { client.connect(URI("wss://example.invalid/session#anchor")) }
            assertEquals(SocketUsage(0, 0, 0), client.usage)
        }
    }

    private companion object {

        private const val FIRST: Byte = 0x11
        private const val SECOND: Byte = -0x23
        private const val WRONG_ROUTE = "/unused"
    }
}
