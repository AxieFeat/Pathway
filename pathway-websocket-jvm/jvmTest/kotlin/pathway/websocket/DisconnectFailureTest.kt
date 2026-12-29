package pathway.websocket

import java.lang.reflect.Proxy
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.eclipse.jetty.websocket.api.Session
import pathway.websocket.jetty.SocketHub
import pathway.websocket.jetty.TrackedJettyPeer

internal class DisconnectFailureTest {

    @Test
    fun reentrantAbortRetainsTheSlotAndFirstOriginUntilDisconnectThrows() {
        val options = LoopbackFixtures.options.copy(maxConnections = 1)
        val limits = TrackedWriteLimits(LoopbackFixtures.MESSAGE_LIMIT.toLong(), 1)
        SocketHub(options, limits).use { hub ->
            val peer = assertIs<TrackedJettyPeer>(hub.reserve(isInbound = true))
            val attempts = AtomicInteger()
            val completions = AtomicInteger()
            val expected = TransportTermination(LoopbackFixtures.ABNORMAL_CLOSE, TerminationOrigin.LOCAL_CANCEL)
            val completion = peer.termination.thenApply { code ->
                assertFalse(Thread.holdsLock(hub))
                assertEquals(SocketUsage(0, 0, 0), hub.usage)
                completions.incrementAndGet()
                code
            }
            peer.onWebSocketOpen(failingSession {
                assertFalse(Thread.holdsLock(hub))
                assertNull(hub.pollAccepted())
                assertNull(hub.reserve(isInbound = false))
                assertEquals(expected, peer.terminationDetail)
                peer.onWebSocketError(IllegalStateException())
                assertFalse(peer.termination.toCompletableFuture().isDone)
                attempts.incrementAndGet()
            })

            peer.cancel()
            peer.cancel()

            assertEquals(expected.status, completion.toCompletableFuture().get(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS))
            assertEquals(expected, peer.terminationDetail)
            assertEquals(1, attempts.get())
            assertEquals(1, completions.get())
            assertNotNull(hub.reserve(isInbound = false)).cancel()
        }
    }

    @Test
    fun hubCloseContinuesAfterTheFirstDisconnectFails() {
        val attempts = AtomicInteger()
        val hub = SocketHub(LoopbackFixtures.options)
        hub.use {
            val peers = List(2) {
                val peer = assertNotNull(hub.reserve(isInbound = true))
                peer.onWebSocketOpen(failingSession { attempts.incrementAndGet() })
                peer
            }

            hub.close()
            hub.close()

            assertEquals(2, attempts.get())
            assertEquals(SocketUsage(0, 0, 0), hub.usage)
            assertNull(hub.pollAccepted())
            for (peer in peers) assertEquals(LoopbackFixtures.ABNORMAL_CLOSE, LoopbackFixtures.status(peer))
        }
    }

    @Test
    fun lateOpenAfterCancellationDoesNotRetireTheReplacement() {
        SocketHub(LoopbackFixtures.options.copy(maxConnections = 1)).use { hub ->
            val old = assertNotNull(hub.reserve(isInbound = false))
            old.cancel()
            val replacement = assertNotNull(hub.reserve(isInbound = false))
            val attempts = AtomicInteger()

            old.onWebSocketOpen(failingSession { attempts.incrementAndGet() })

            assertEquals(1, attempts.get())
            assertEquals(LoopbackFixtures.ABNORMAL_CLOSE, LoopbackFixtures.status(old))
            assertEquals(1, hub.usage.connections)
            assertFalse(replacement.termination.toCompletableFuture().isDone)
        }
    }

    private fun failingSession(onDisconnect: () -> Unit): Session =
        Proxy.newProxyInstance(Session::class.java.classLoader, arrayOf(Session::class.java)) { _, method, _ ->
            when (method.name) {
                "demand" -> null
                "disconnect" -> {
                    onDisconnect()
                    throw IllegalStateException()
                }
                else -> throw AssertionError("Unexpected session call: " + method.name)
            }
        } as Session
}
