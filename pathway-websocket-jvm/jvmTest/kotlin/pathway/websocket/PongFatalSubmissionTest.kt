package pathway.websocket

import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import org.eclipse.jetty.websocket.api.Callback
import pathway.websocket.jetty.SocketHub
import pathway.websocket.jetty.TrackedJettyPeer

internal class PongFatalSubmissionTest {

    @Test
    fun fatalSubmissionRetiresAdmissionAndRethrowsTheOriginalFailureExactlyOnce() {
        for (throwsDuringAcknowledgement in listOf(false, true)) {
            val options = LoopbackFixtures.options.copy(maxConnections = 1)
            val limits = TrackedWriteLimits(options.session.messageBytes.toLong(), 1)
            SocketHub(options, limits).use { hub ->
                val peer = assertIs<TrackedJettyPeer>(hub.reserve(isInbound = true, secureExpected = true))
                val socket = PongTestSocket(PongTestSocket.Mode.THROW_FATAL)
                peer.onWebSocketOpen(socket.session)
                socket.awaitDemands(1)
                val acknowledgementFailure = IllegalStateException(ACKNOWLEDGEMENT_FAILURE)
                var reports = 0
                val callback = Callback.from({ throw AssertionError(UNEXPECTED_SUCCESS) }, { cause ->
                    assertFalse(Thread.holdsLock(hub))
                    assertSame(socket.fatalSubmissionFailure, cause)
                    reports++
                    if (throwsDuringAcknowledgement) throw acknowledgementFailure
                })

                val failure = assertFailsWith<AssertionError> { peer.onWebSocketFrame(socket.frame(), callback) }

                assertSame(socket.fatalSubmissionFailure, failure)
                val suppressed: List<Throwable> = if (throwsDuringAcknowledgement) listOf(acknowledgementFailure) else emptyList()
                assertEquals(suppressed, failure.suppressedExceptions)
                assertEquals(1, reports)
                assertEquals(1, socket.disconnects)
                assertEquals(1, socket.demands)
                assertEquals(SocketUsage(0, 0, 0), hub.usage)
                assertEquals(LoopbackFixtures.ABNORMAL_CLOSE, LoopbackFixtures.status(peer))
                assertEquals(TransportTermination(LoopbackFixtures.ABNORMAL_CLOSE, TerminationOrigin.TRANSPORT_FAILURE), peer.terminationDetail)
                assertNull(hub.pollAccepted())

                val replacement = assertNotNull(hub.reserve(isInbound = false))
                socket.pongReply().fail(IOException(STALE_COMPLETION))
                socket.pongReply().succeed()
                assertEquals(1, reports)
                assertEquals(1, socket.disconnects)
                assertEquals(SocketUsage(1, 0, 0), hub.usage)
                replacement.cancel()
            }
        }
    }

    private companion object {

        private const val ACKNOWLEDGEMENT_FAILURE = "controlled fatal submission acknowledgement failure"
        private const val UNEXPECTED_SUCCESS = "fatal submission cannot acknowledge success"
        private const val STALE_COMPLETION = "stale native completion"
    }
}
