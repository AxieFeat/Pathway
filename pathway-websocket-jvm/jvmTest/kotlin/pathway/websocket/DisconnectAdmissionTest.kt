package pathway.websocket

import java.lang.reflect.Proxy
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import org.eclipse.jetty.websocket.api.Callback
import org.eclipse.jetty.websocket.api.Session
import pathway.websocket.jetty.SocketHub
import pathway.websocket.jetty.TrackedJettyPeer

internal class DisconnectAdmissionTest {

    @Test
    fun cancellingAnEstablishedPeerRetainsItsPlatformSlotWhileDisconnectRuns() {
        val options = LoopbackFixtures.options.copy(maxConnections = 1)
        val executor = Executors.newSingleThreadExecutor()
        val gate = DisconnectGate()

        try {
            SocketHub(options).use { hub ->
                val peer = assertNotNull(hub.reserve(isInbound = true))
                peer.onWebSocketOpen(gate.session)
                val continuation = peer.termination.thenApply { status ->
                    assertFalse(Thread.holdsLock(hub))
                    assertEquals(LoopbackFixtures.ABNORMAL_CLOSE, status)
                    assertNotNull(hub.reserve(isInbound = false)).cancel()
                    true
                }
                val cancelling = executor.submit(peer::cancel)

                try {
                    gate.awaitDisconnect()
                    assertNull(hub.pollAccepted(), "A cancelled peer must not remain in the incoming queue.")
                    assertFalse(peer.termination.toCompletableFuture().isDone)
                    val occupied = hub.usage.connections
                    val premature = hub.reserve(isInbound = true)
                    premature?.cancel()
                    assertNull(premature, "A second platform slot opened before the old disconnect returned.")
                    assertEquals(1, occupied)
                } finally {
                    gate.release()
                    cancelling.get(WAIT, TimeUnit.SECONDS)
                }

                assertEquals(LoopbackFixtures.ABNORMAL_CLOSE, LoopbackFixtures.status(peer))
                assertTrue(continuation.toCompletableFuture().get(WAIT, TimeUnit.SECONDS))
                assertEquals(SocketUsage(0, 0, 0), hub.usage)
                assertNotNull(hub.reserve(isInbound = true)).cancel()
            }
        } finally {
            gate.release()
            executor.shutdownNow()
        }
    }

    @Test
    fun cancellingReleasesPortableQueuesButNotTheOutstandingNativeWriteCredit() {
        val options = LoopbackFixtures.options.copy(maxConnections = 1)
        val limits = TrackedWriteLimits(LoopbackFixtures.MESSAGE_LIMIT.toLong(), 1)
        val payload = byteArrayOf(1, 0, -1)
        val expected = TrackedWriterUsage(payload.size.toLong(), 1, payload.size.toLong(), 1)
        val executor = Executors.newSingleThreadExecutor()
        val gate = DisconnectGate()

        try {
            SocketHub(options, limits).use { hub ->
                val peer = assertIs<TrackedJettyPeer>(hub.reserve(isInbound = true))
                peer.onWebSocketOpen(gate.session)
                val deadline = TimeSource.Monotonic.markNow() + WAIT.seconds
                val offered = assertIs<TrackedOffer.Accepted>(peer.offerTracked(payload, deadline, payload.size))
                val callback = gate.awaitWrite()
                assertEquals(expected, hub.writerUsage)
                assertEquals(payload.size.toLong(), hub.usage.retainedBytes)
                val cancelling = executor.submit(peer::cancel)

                try {
                    gate.awaitDisconnect()
                    assertEquals(SocketUsage(1, 0, 0), hub.usage)
                    assertEquals(expected, hub.writerUsage)
                    assertEquals(TrackedWriteState.CANCELLED, offered.ticket.state)
                    assertNull(hub.reserve(isInbound = false))
                } finally {
                    gate.release()
                    cancelling.get(WAIT, TimeUnit.SECONDS)
                }

                assertEquals(TerminationOrigin.LOCAL_CANCEL, assertNotNull(peer.terminationDetail).origin)
                assertEquals(expected, hub.writerUsage)
                val fresh = assertNotNull(hub.reserve(isInbound = false))
                callback.succeed()
                assertEquals(TrackedWriterUsage(0, 0, 0, 0), hub.writerUsage)
                assertEquals(TrackedWriteState.CANCELLED, offered.ticket.state)
                fresh.cancel()
            }
        } finally {
            gate.release()
            executor.shutdownNow()
        }
    }

    private class DisconnectGate {

        private val entered = CountDownLatch(1)
        private val released = CountDownLatch(1)
        private val write = CompletableFuture<Callback>()

        val session = Proxy.newProxyInstance(Session::class.java.classLoader, arrayOf(Session::class.java)) { _, method, arguments ->
            when (method.name) {
                "demand" -> {
                    null
                }
                "sendBinary" -> {
                    check(write.complete(checkNotNull(arguments)[1] as Callback)) { "Unexpected second native write." }
                    null
                }
                "disconnect" -> {
                    entered.countDown()
                    check(released.await(WAIT, TimeUnit.SECONDS)) { "Test did not release the disconnect gate." }
                    null
                }
                else -> {
                    error("Unexpected session operation: ${method.name}")
                }
            }
        } as Session

        fun awaitWrite(): Callback = write.get(WAIT, TimeUnit.SECONDS)

        fun awaitDisconnect() {
            assertTrue(entered.await(WAIT, TimeUnit.SECONDS), "The fake engine never entered disconnect.")
        }

        fun release() {
            released.countDown()
        }
    }

    private companion object {

        private const val WAIT = 6L
    }
}
