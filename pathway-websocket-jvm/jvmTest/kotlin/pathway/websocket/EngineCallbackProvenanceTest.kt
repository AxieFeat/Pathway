package pathway.websocket

import java.io.IOException
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.eclipse.jetty.websocket.api.Callback
import org.eclipse.jetty.websocket.api.Session
import org.eclipse.jetty.websocket.api.StatusCode
import pathway.session.CloseReason
import pathway.session.OfferResult
import pathway.session.SessionGroup
import pathway.session.WebSocketSession
import pathway.websocket.jetty.JettyPeer
import pathway.websocket.jetty.SocketHub

internal class EngineCallbackProvenanceTest {

    @Test
    fun nativeBinaryFailureTerminatesWithTransportProvenance() {
        fixture { peer, core, socket ->
            assertEquals(OfferResult.ACCEPTED, peer.send(PAYLOAD))
            peer.drive()

            socket.failWrite()
            assertEquals(CloseReason.WRITE_FAILED, core.closeReason)
            assertTerminal(peer, socket, StatusCode.ABNORMAL, TerminationOrigin.TRANSPORT_FAILURE)
        }
    }

    @Test
    fun failedNativeCloseDoesNotInventCallerCancellationWithoutPriorIntent() {
        fixture { peer, core, socket ->
            // Deliberately model a terminal portable core without a recorded adapter intent.
            // This defensive callback case does not claim that normal peer-close processing omits its origin.
            core.peerClosed()
            peer.drive()

            assertEquals(StatusCode.SERVER_ERROR, socket.closeCode)
            socket.failClose()
            assertTerminal(peer, socket, StatusCode.SERVER_ERROR, TerminationOrigin.TRANSPORT_FAILURE)
        }
    }

    @Test
    fun failedNativeCloseDoesNotOverwritePriorLocalCloseIntent() {
        fixture { peer, _, socket ->
            peer.requestClose()
            peer.drive()

            assertEquals(StatusCode.NORMAL, socket.closeCode)
            socket.failClose()
            assertTerminal(peer, socket, StatusCode.ABNORMAL, TerminationOrigin.LOCAL_REQUEST)
        }
    }

    @Test
    fun lateNativeCloseAfterFailedWriteCannotOverwriteTheTransportObservation() {
        fixture { peer, core, socket ->
            assertEquals(OfferResult.ACCEPTED, peer.send(PAYLOAD))
            // Put the portable owner in the exact intermediate WRITE_FAILED state before driving the close action.
            assertNotNull(core.nextWrite()).fail()
            peer.drive()

            assertEquals(StatusCode.SERVER_ERROR, socket.closeCode)
            socket.failClose()
            assertTerminal(peer, socket, StatusCode.SERVER_ERROR, TerminationOrigin.TRANSPORT_FAILURE)
        }
    }

    private fun fixture(action: (ObservedTransport, WebSocketSession, ControlledCallbacks) -> Unit) {
        val options = LoopbackFixtures.options.copy(maxConnections = 1)
        val group = SessionGroup.create(options.maxConnections, options.maxBytes, options.maxMessages)
        val core = assertNotNull(group.tryOpen(options.session))
        SocketHub(options).use { hub ->
            // Drive the real JettyPeer state machine manually: no registered peers means no scheduled timer thread.
            val socket = ControlledCallbacks()
            val peer = ObservedTransport(hub, core)
            peer.onWebSocketOpen(socket.session)

            try {
                action(peer, core, socket)
            } finally {
                peer.cancel()
            }
        }
    }

    private fun assertTerminal(peer: ObservedTransport, socket: ControlledCallbacks, status: Int, origin: TerminationOrigin) {
        val expected = TransportTermination(status, origin)
        assertEquals(status, LoopbackFixtures.status(peer))
        assertEquals(expected, peer.detail)
        assertEquals(1, socket.disconnects)

        // The real late close callback must acknowledge without changing the prior terminal observation.
        var acknowledged = false
        peer.onWebSocketClose(StatusCode.NORMAL, null, Callback.from({ acknowledged = true }, { failure -> throw failure }))
        assertTrue(acknowledged)
        assertEquals(expected, peer.detail)
        assertEquals(status, LoopbackFixtures.status(peer))
        assertEquals(1, socket.disconnects)
    }

    private class ObservedTransport(hub: SocketHub, core: WebSocketSession) : JettyPeer(hub, core, false) {

        val detail: TransportTermination? get() = terminalDetail
    }

    private class ControlledCallbacks {

        private var writer: Callback? = null
        private var closer: Callback? = null
        var closeCode: Int? = null
            private set
        var disconnects = 0
            private set

        val session = Proxy.newProxyInstance(Session::class.java.classLoader, arrayOf(Session::class.java)) { _, method, arguments ->
            when (method.name) {
                "demand" -> {
                    null
                }
                "sendBinary" -> {
                    assertNull(writer)
                    writer = checkNotNull(arguments)[1] as Callback
                    null
                }
                "close" -> {
                    assertNull(closer)
                    val call = checkNotNull(arguments)
                    closeCode = call[0] as Int
                    closer = call[2] as Callback
                    null
                }
                "disconnect" -> {
                    disconnects++
                    null
                }
                else -> {
                    error("Unexpected session operation: ${method.name}")
                }
            }
        } as Session

        fun failWrite() {
            assertNotNull(writer).fail(IOException("Controlled native write failure."))
        }

        fun failClose() {
            assertNotNull(closer).fail(IOException("Controlled native close failure."))
        }
    }

    private companion object {

        private val PAYLOAD = byteArrayOf(1, -2, 0)
    }
}
