package pathway.websocket

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import org.eclipse.jetty.websocket.api.Callback
import pathway.websocket.jetty.SocketHub
import pathway.websocket.jetty.TrackedJettyPeer

internal class PongCompletionBoundaryTest {

    @Test
    fun failedPongAlwaysRetiresAdmissionButLateDataCreditStillBelongsToTheExactWrite() {
        fixture(PongTestSocket.Mode.HELD) { hub, peer, socket ->
            val old = accept(peer)
            val write = socket.awaitDataWrite()
            val retained = TrackedWriterUsage(DATA.size.toLong(), 1, DATA.size.toLong(), 1)
            assertEquals(retained, hub.writerUsage)
            assertEquals(SocketUsage(1, DATA.size.toLong(), 1), hub.usage)
            assertEquals(TrackedOffer.WouldBlock, offer(peer))
            val ackFailure = IllegalStateException(ACK_FAILURE)
            val nativeFailure = IOException(NATIVE_FAILURE)
            var succeeded = 0
            var failed = 0
            val completed = peer.termination.thenApply { code ->
                assertFalse(Thread.holdsLock(hub))
                assertEquals(SocketUsage(0, 0, 0), hub.usage)
                code
            }
            val callback = Callback.from({ succeeded++ }, { cause ->
                assertFalse(Thread.holdsLock(hub))
                assertSame(nativeFailure, cause)
                failed++
                throw ackFailure
            })
            peer.onWebSocketFrame(socket.frame(), callback)

            val reply = socket.pongReply()
            val thrown = assertFailsWith<IllegalStateException> { reply.fail(nativeFailure) }

            assertSame(ackFailure, thrown)
            assertEquals(0, succeeded)
            assertEquals(1, failed)
            assertEquals(LoopbackFixtures.ABNORMAL_CLOSE, completed.toCompletableFuture().get(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS))
            assertTerminal(hub, peer, socket)
            assertEquals(TrackedWriteState.FAILED, old.state)
            assertEquals(retained, hub.writerUsage)

            reply.succeed()
            reply.fail(nativeFailure)
            assertEquals(0, succeeded)
            assertEquals(1, failed)

            val freshSocket = PongTestSocket(PongTestSocket.Mode.HELD)
            val fresh = assertIs<TrackedJettyPeer>(hub.reserve(isInbound = false))
            fresh.onWebSocketOpen(freshSocket.session)
            freshSocket.awaitDemands(1)
            assertEquals(TrackedOffer.WouldBlock, offer(fresh))
            write.succeed()
            assertEquals(EMPTY_WRITER, hub.writerUsage)

            val next = accept(fresh)
            val current = freshSocket.awaitDataWrite()
            write.fail(nativeFailure)
            assertEquals(retained, hub.writerUsage)
            current.succeed()
            assertEquals(TrackedWriteState.LOCAL_COMPLETE, next.state)
            assertEquals(EMPTY_WRITER, hub.writerUsage)
            fresh.cancel()
        }
    }

    @Test
    fun successfulPongWithThrowingAcknowledgementDoesNotCallFailureCallbackAgain() {
        for (mode in listOf(PongTestSocket.Mode.INLINE_SUCCESS, PongTestSocket.Mode.HELD)) {
            fixture(mode) { hub, peer, socket ->
                val ackFailure = if (mode == PongTestSocket.Mode.HELD) AssertionError(ACK_FAILURE) else IllegalStateException(ACK_FAILURE)
                var succeeded = 0
                var failed = 0
                val callback = Callback.from({
                    assertFalse(Thread.holdsLock(hub))
                    succeeded++
                    throw ackFailure
                }, { _ -> failed++ })

                val thrown = assertFailsWith<Throwable> {
                    peer.onWebSocketFrame(socket.frame(), callback)
                    if (mode == PongTestSocket.Mode.HELD) socket.pongReply().succeed()
                }

                assertSame(ackFailure, thrown)
                assertEquals(1, succeeded)
                assertEquals(0, failed)
                assertTerminal(hub, peer, socket)
                socket.pongReply().fail(IOException(NATIVE_FAILURE))
                assertEquals(0, failed)
                assertEquals(1, succeeded)
            }
        }
    }

    @Test
    fun demandIsNotReleasedUntilTheSuccessfulBorrowedAcknowledgementReturns() {
        fixture(PongTestSocket.Mode.INLINE_SUCCESS) { hub, peer, socket ->
            var acknowledged = 0
            val callback = Callback.from({
                assertFalse(Thread.holdsLock(hub))
                assertEquals(1, socket.demands)
                peer.drive()
                assertEquals(1, socket.demands)
                acknowledged++
            }, { cause -> throw AssertionError(cause) })

            peer.onWebSocketFrame(socket.frame(), callback)
            socket.awaitDemands(2)

            assertEquals(1, acknowledged)
            assertFalse(peer.termination.toCompletableFuture().isDone)
            socket.pongReply().succeed()
            socket.pongReply().fail(IOException(NATIVE_FAILURE))
            assertEquals(1, acknowledged)
            assertEquals(2, socket.demands)
            assertFalse(peer.termination.toCompletableFuture().isDone)
        }
    }

    @Test
    fun synchronousSubmissionFailureReportsTheNativeCauseAndIgnoresAStaleCompletion() {
        fixture(PongTestSocket.Mode.THROW) { hub, peer, socket ->
            var failure: Throwable? = null
            var notified = 0
            val callback = Callback.from({ throw AssertionError(ACK_FAILURE) }, { cause ->
                assertFalse(Thread.holdsLock(hub))
                failure = cause
                notified++
            })

            peer.onWebSocketFrame(socket.frame(), callback)

            assertSame(socket.submissionFailure, failure)
            assertEquals(1, notified)
            assertTerminal(hub, peer, socket)
            socket.pongReply().succeed()
            socket.pongReply().fail(IOException(NATIVE_FAILURE))
            assertEquals(1, notified)
        }
    }

    private fun fixture(mode: PongTestSocket.Mode, action: (SocketHub, TrackedJettyPeer, PongTestSocket) -> Unit) {
        val base = LoopbackFixtures.options
        val options = base.copy(maxConnections = 1, session = base.session.copy(maxAge = LEASE))
        val limits = TrackedWriteLimits(options.session.messageBytes.toLong(), 1)
        SocketHub(options, limits).use { hub ->
            val peer = assertIs<TrackedJettyPeer>(hub.reserve(isInbound = true, secureExpected = true))
            val socket = PongTestSocket(mode)
            peer.onWebSocketOpen(socket.session)
            socket.awaitDemands(1)
            action(hub, peer, socket)
        }
    }

    private fun offer(peer: TrackedJettyPeer): TrackedOffer =
        peer.offerTracked(DATA, TimeSource.Monotonic.markNow() + LEASE, DATA.size)

    private fun accept(peer: TrackedJettyPeer): TrackedWriteTicket = assertIs<TrackedOffer.Accepted>(offer(peer)).ticket

    private fun assertTerminal(hub: SocketHub, peer: TrackedJettyPeer, socket: PongTestSocket) {
        assertEquals(LoopbackFixtures.ABNORMAL_CLOSE, LoopbackFixtures.status(peer))
        assertEquals(TransportTermination(LoopbackFixtures.ABNORMAL_CLOSE, TerminationOrigin.TRANSPORT_FAILURE), peer.terminationDetail)
        assertEquals(SocketUsage(0, 0, 0), hub.usage)
        assertNull(hub.pollAccepted())
        assertEquals(1, socket.disconnects)
    }

    private companion object {

        private const val ACK_FAILURE = "controlled borrowed acknowledgement failure"
        private const val NATIVE_FAILURE = "controlled native PONG failure"

        private val LEASE = 60.seconds
        private val DATA = byteArrayOf(1, 2, 3)
        private val EMPTY_WRITER = TrackedWriterUsage(0L, 0, 0L, 0)
    }
}
