package pathway.websocket

import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import org.eclipse.jetty.websocket.api.Session
import org.eclipse.jetty.websocket.api.StatusCode
import pathway.session.OfferResult
import pathway.session.SessionGroup
import pathway.websocket.jetty.EngineAction
import pathway.websocket.jetty.PeerState
import pathway.websocket.jetty.SocketHub

internal class CloseProvenanceTest {

    @Test
    fun observingWriteFailureBeforeTheIoCallbackRetiresThePeerPreservesTransportOrigin() {
        observeWriteFailure(null, TerminationOrigin.TRANSPORT_FAILURE)
    }

    @Test
    fun aPreviousLocalCloseIntentIsNotOverwrittenByWriteFailure() {
        observeWriteFailure(TerminationOrigin.LOCAL_REQUEST, TerminationOrigin.LOCAL_REQUEST)
    }

    private fun observeWriteFailure(previous: TerminationOrigin?, expected: TerminationOrigin) {
        val options = LoopbackFixtures.options.copy(maxConnections = 1)
        val core = assertNotNull(SessionGroup.create(options.maxConnections, options.maxBytes, options.maxMessages).tryOpen(options.session))
        SocketHub(options).use { hub ->
            val state = PeerState(hub, core)
            state.socket = unusedSocket()
            state.isDemanded = true
            if (previous != null) {
                state.noteOrigin(previous)
            }
            assertEquals(OfferResult.ACCEPTED, core.send(byteArrayOf(1)))
            val action = assertIs<EngineAction.Write>(state.next())

            // Recreate the prior callback-to-timer interleaving: the portable lease has failed
            // before the transport is finalized. The timer must classify this state on its own.
            action.lease.fail()
            val close = assertIs<EngineAction.Close>(state.next())
            assertEquals(StatusCode.SERVER_ERROR, close.code)
            assertEquals(expected, state.origin)
        }
    }

    private fun unusedSocket(): Session = Proxy.newProxyInstance(Session::class.java.classLoader, arrayOf(Session::class.java)) { _, method, _ ->
        error("The state test must not invoke native operations: ${method.name}")
    } as Session
}
