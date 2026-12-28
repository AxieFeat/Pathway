package pathway.websocket

import java.lang.reflect.Proxy
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import org.eclipse.jetty.websocket.api.Callback
import org.eclipse.jetty.websocket.api.Session
import pathway.websocket.jetty.SocketHub
import pathway.websocket.jetty.TrackedJettyPeer

internal class CloseAcknowledgementTest {

    @Test
    fun abnormalCloseReleasesAdmissionEvenWhenAcknowledgementThrows() {
        val limits = TrackedWriteLimits(LoopbackFixtures.MESSAGE_LIMIT.toLong(), 1)
        SocketHub(LoopbackFixtures.options.copy(maxConnections = 1), limits).use { hub ->
            val peer = assertIs<TrackedJettyPeer>(hub.reserve(isInbound = true, secureExpected = true))
            peer.onWebSocketOpen(session())
            assertTrue(peer.secureTransport)
            val failure = IllegalStateException()
            val completed = peer.termination.thenApply { code ->
                assertFalse(Thread.holdsLock(hub))
                assertEquals(SocketUsage(0, 0, 0), hub.usage)
                code
            }
            val callback = Callback.from({
                assertFalse(Thread.holdsLock(hub))
                assertFalse(completed.toCompletableFuture().isDone)
                assertEquals(1, hub.usage.connections)
                throw failure
            }, { cause -> throw AssertionError(cause) })

            val thrown = assertFailsWith<IllegalStateException> {
                peer.onWebSocketClose(LoopbackFixtures.ABNORMAL_CLOSE, null, callback)
            }

            assertSame(failure, thrown)
            assertNull(hub.pollAccepted())
            assertEquals(LoopbackFixtures.ABNORMAL_CLOSE, completed.toCompletableFuture().get(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS))
            val expected = TransportTermination(LoopbackFixtures.ABNORMAL_CLOSE, TerminationOrigin.TRANSPORT_FAILURE)
            assertEquals(expected, peer.terminationDetail)
            peer.cancel()
            assertEquals(expected, peer.terminationDetail)
            assertNotNull(hub.reserve(isInbound = false)).cancel()
        }
    }

    private fun session(): Session =
        Proxy.newProxyInstance(Session::class.java.classLoader, arrayOf(Session::class.java)) { _, method, _ ->
            when (method.name) {
                "isSecure" -> true
                "demand" -> null
                else -> throw AssertionError("Unexpected session call: " + method.name)
            }
        } as Session
}
