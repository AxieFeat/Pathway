package pathway.websocket

import java.net.InetSocketAddress
import java.net.URI
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import org.eclipse.jetty.websocket.api.Callback
import pathway.websocket.jetty.JettyClient
import pathway.websocket.jetty.NativeBinaryWriter
import pathway.websocket.reconnect.JvmReconnectController

internal class TrackedSecureWriterTest {

    @Test
    fun deliveredSecureMessageWithHeldCompletionRetainsCreditAcrossDeadlineAndIndependentPeerProgress() {
        val fixture = TlsFixture.create()
        val address = InetSocketAddress("127.0.0.1", 0)
        val clock = Clock()
        val gate = HeldCallback()
        val limits = TrackedWriteLimits(128L, 2)

        JvmWebSocketServer.listenTlsTracked(address, fixture.serverContext, LoopbackFixtures.options, limits).use { server ->
            JettyClient.open(LoopbackFixtures.options, fixture.trust, limits, gate.writer).use { client ->
                try {
                    val endpoint = URI("wss://localhost:${server.port}${JvmWebSocketServer.PATH}")
                    val first = connect(client, endpoint)
                    val receiver = assertIs<TrackedSocketPeer>(LoopbackFixtures.awaitValue(server::pollAccepted))
                    val second = connect(client, endpoint)
                    val otherReceiver = assertIs<TrackedSocketPeer>(LoopbackFixtures.awaitValue(server::pollAccepted))
                    assertTrue(first.secureTransport && receiver.secureTransport && second.secureTransport && otherReceiver.secureTransport)
                    assertTrue(first.openedAt.hasPassedNow() && receiver.openedAt.hasPassedNow())
                    assertEquals(TrackedOffer.Expired, first.offerTracked(FIRST, clock.markNow(), FIRST.size))
                    assertEquals(EMPTY, client.writerUsage)

                    val deadline = clock.markNow() + 200.milliseconds
                    val held = assertIs<TrackedOffer.Accepted>(first.offerTracked(FIRST, deadline, FIRST.size)).ticket
                    val deliveredCallback = gate.completion.get(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS)
                    assertContentEquals(FIRST, LoopbackFixtures.awaitValue(receiver::poll))
                    assertEquals(TrackedWriteState.PENDING, held.state)
                    assertEquals(FIRST_USAGE, client.writerUsage)
                    assertEquals(TrackedOffer.WouldBlock, first.offerTracked(SECOND, deadline, SECOND.size))

                    val independent = assertIs<TrackedOffer.Accepted>(second.offerTracked(SECOND, deadline, SECOND.size)).ticket
                    assertContentEquals(SECOND, LoopbackFixtures.awaitValue(otherReceiver::poll))
                    assertEquals(TrackedWriteState.LOCAL_COMPLETE, awaitTerminal(independent))
                    assertEquals(FIRST_USAGE, client.writerUsage)

                    clock.advance(200.milliseconds)
                    assertEquals(TrackedWriteState.EXPIRED, awaitTerminal(held))
                    val closeStatus = LoopbackFixtures.status(first)
                    assertEquals(TransportTermination(closeStatus, TerminationOrigin.LOCAL_DEADLINE), first.terminationDetail)
                    assertEquals(FIRST_USAGE, client.writerUsage)

                    deliveredCallback.run()
                    awaitUsage(client, EMPTY)
                    assertEquals(TrackedWriteState.EXPIRED, held.state)

                    second.requestClose()
                    assertEquals(LoopbackFixtures.NORMAL_CLOSE, LoopbackFixtures.status(second))
                    assertEquals(TerminationOrigin.LOCAL_REQUEST, assertNotNull(second.terminationDetail).origin)
                } finally {
                    gate.release()
                }
            }
        }
    }

    @Test
    fun trackedPlaintextDoesNotAttestTlsAndLocalCancellationHasDistinctProvenance() {
        JvmWebSocketServer.listenLoopbackTracked(LoopbackFixtures.options).use { server ->
            JvmWebSocketClient.openTracked(LoopbackFixtures.options).use { client ->
                val peer = connect(client, LoopbackFixtures.uri(server.port))
                val receiver = assertIs<TrackedSocketPeer>(LoopbackFixtures.awaitValue(server::pollAccepted))
                assertFalse(peer.secureTransport)
                assertFalse(receiver.secureTransport)
                peer.cancel()
                assertEquals(LoopbackFixtures.ABNORMAL_CLOSE, LoopbackFixtures.status(peer))
                assertEquals(TerminationOrigin.LOCAL_CANCEL, assertNotNull(peer.terminationDetail).origin)
            }
        }
    }

    @Test
    fun actualAbnormalLoopbackLossAllowsFreshTypedAcquisitionWithoutOldPeerReplay() {
        JvmWebSocketServer.listenLoopbackTracked(LoopbackFixtures.options).use { server ->
            JvmWebSocketClient.openTracked(LoopbackFixtures.options).use { client ->
                val endpoint = LoopbackFixtures.uri(server.port)
                JvmReconnectController(client, endpoint).use { controller ->
                    val original = assertIs<TrackedSocketPeer>(controller.open().connection.toCompletableFuture().get(
                        LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS,
                    ))
                    val remote = LoopbackFixtures.awaitValue(server::pollAccepted)
                    remote.cancel()
                    assertEquals(LoopbackFixtures.ABNORMAL_CLOSE, LoopbackFixtures.status(original))
                    val loss = assertNotNull(original.terminationDetail)
                    assertEquals(TerminationOrigin.TRANSPORT_FAILURE, loss.origin)
                    val fresh = assertIs<TrackedSocketPeer>(controller.recoverAfter(loss).connection.toCompletableFuture().get(
                        LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS,
                    ))
                    val current = LoopbackFixtures.awaitValue(server::pollAccepted)
                    assertTrue(original !== fresh && current !== remote)
                    assertEquals(TrackedOffer.Closed, original.offerTracked(FIRST, Clock().markNow() + 200.milliseconds, FIRST.size))
                    assertEquals(EMPTY, client.writerUsage)
                    fresh.cancel()
                }
            }
        }
    }

    private fun connect(client: JvmWebSocketClient, endpoint: URI): TrackedSocketPeer =
        assertIs<TrackedSocketPeer>(client.connect(endpoint).get(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS))

    private fun awaitTerminal(ticket: TrackedWriteTicket): TrackedWriteState =
        LoopbackFixtures.awaitValue { ticket.state.takeUnless { it == TrackedWriteState.PENDING } }

    private fun awaitUsage(client: TrackedWebSocketClient, expected: TrackedWriterUsage) {
        assertEquals(expected, LoopbackFixtures.awaitValue { client.writerUsage.takeIf { it == expected } })
    }

    // Only the delivery of the first real native callback is held. Remote application receipt is observed separately.
    private class HeldCallback {

        private val first = AtomicBoolean(true)
        private val released = AtomicBoolean(false)
        val completion = CompletableFuture<Runnable>()

        val writer = NativeBinaryWriter { socket, payload, callback ->
            if (first.compareAndSet(true, false)) {
                socket.sendBinary(payload, Callback.from(
                    { completion.complete(Runnable { if (released.compareAndSet(false, true)) callback.succeed() }) },
                    { cause -> completion.complete(Runnable { if (released.compareAndSet(false, true)) callback.fail(cause) }) },
                ))
            } else {
                socket.sendBinary(payload, callback)
            }
        }

        fun release() {
            completion.getNow(null)?.run()
        }
    }

    // Atomic visibility lets the actual socket timer observe a deterministic local deadline without a wall-time SLA.
    private class Clock : TimeSource {

        private val value = AtomicLong()

        override fun markNow(): TimeMark {
            val start = value.get()
            return object : TimeMark {
                override fun elapsedNow(): Duration = (value.get() - start).nanoseconds
            }
        }

        fun advance(duration: Duration) {
            value.addAndGet(duration.inWholeNanoseconds)
        }
    }

    private companion object {

        private val FIRST = byteArrayOf(3, 5, 7)
        private val SECOND = byteArrayOf(2, 4)
        private val EMPTY = TrackedWriterUsage(0L, 0, 0L, 0)
        private val FIRST_USAGE = TrackedWriterUsage(FIRST.size.toLong(), 1, FIRST.size.toLong(), 1)
    }
}
