package pathway.websocket

import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.eclipse.jetty.websocket.api.Session
import pathway.session.CloseReason
import pathway.session.OfferResult
import pathway.session.OutboundWrite
import pathway.session.SessionGroup
import pathway.websocket.jetty.EngineAction
import pathway.websocket.jetty.PeerState
import pathway.websocket.jetty.SocketHub

internal class AtomicWriteProvenanceTest {

    @Test
    fun theOwnerRecordsTransportOriginBeforeTheFailedLeaseIsNotified() {
        verifyOrigin(null, TerminationOrigin.TRANSPORT_FAILURE)
    }

    @Test
    fun theAtomicFailureTransitionPreservesAnExistingLocalIntent() {
        verifyOrigin(TerminationOrigin.LOCAL_REQUEST, TerminationOrigin.LOCAL_REQUEST)
    }

    private fun verifyOrigin(previous: TerminationOrigin?, expected: TerminationOrigin) {
        val options = LoopbackFixtures.options.copy(maxConnections = 1)
        val group = SessionGroup.create(options.maxConnections, options.maxBytes, options.maxMessages)
        val core = assertNotNull(group.tryOpen(options.session))
        SocketHub(options).use { hub ->
            val state = PeerState(hub, core)
            state.socket = unusedSocket()
            state.isDemanded = true
            if (previous != null) {
                state.noteOrigin(previous)
            }
            assertEquals(OfferResult.ACCEPTED, core.send(byteArrayOf(1)))
            val action = assertIs<EngineAction.Write>(state.next())
            var notified = false
            val observed = object : OutboundWrite by action.lease {

                override fun fail() {
                    assertTrue(Thread.holdsLock(hub))
                    assertEquals(expected, state.origin)
                    notified = true
                    action.lease.fail()
                }
            }

            synchronized(hub) { state.failWrite(observed) }
            assertTrue(notified)
            assertEquals(CloseReason.WRITE_FAILED, core.closeReason)
            assertEquals(expected, state.origin)
        }
    }

    private fun unusedSocket(): Session = Proxy.newProxyInstance(Session::class.java.classLoader, arrayOf(Session::class.java)) { _, method, _ ->
        error("The atomic state test must not invoke native operations: ${method.name}")
    } as Session
}
