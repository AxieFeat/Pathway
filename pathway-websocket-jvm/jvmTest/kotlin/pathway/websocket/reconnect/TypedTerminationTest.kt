package pathway.websocket.reconnect

import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue
import pathway.session.reconnect.ReconnectFailure
import pathway.session.reconnect.ReconnectStop
import pathway.websocket.TerminationOrigin
import pathway.websocket.TransportTermination

internal class TypedTerminationTest {

    @Test
    fun onlyObservedRemoteOrTransportFailureWithEligibleStatusMayInitiateADial() {
        val client = ControlledDialer()
        JvmReconnectController(client, client.target).use { controller ->
            for (origin in listOf(
                TerminationOrigin.LOCAL_REQUEST, TerminationOrigin.LOCAL_POLICY,
                TerminationOrigin.LOCAL_DEADLINE, TerminationOrigin.UNKNOWN,
            )) {
                val refused = controller.recoverAfter(TransportTermination(1006, origin))
                val error = assertFailsWith<ExecutionException> { refused.connection.toCompletableFuture().get(WAIT, TimeUnit.SECONDS) }
                val result = assertIs<ReconnectException>(error.cause)
                assertEquals(ReconnectStop.PERMANENT_FAILURE, result.reason)
                assertEquals(0, result.attempts)
            }

            val cancelled = controller.recoverAfter(TransportTermination(1006, TerminationOrigin.LOCAL_CANCEL))
            val cancellation = assertFailsWith<Exception> {
                cancelled.connection.toCompletableFuture().get(WAIT, TimeUnit.SECONDS)
            }
            assertTrue(cancellation is CancellationException || cancellation.cause is CancellationException)

            val protocol = controller.recoverAfter(TransportTermination(1002, TerminationOrigin.PEER_CLOSE))
            val error = assertFailsWith<ExecutionException> { protocol.connection.toCompletableFuture().get(WAIT, TimeUnit.SECONDS) }
            val result = assertIs<ReconnectException>(error.cause)
            assertEquals(ReconnectFailure.PROTOCOL, result.failure)
            assertEquals(0, client.calls.get())

            for (origin in listOf(TerminationOrigin.PEER_CLOSE, TerminationOrigin.TRANSPORT_FAILURE)) {
                val recovery = controller.recoverAfter(TransportTermination(1006, origin))
                val peer = ObservedPeer()
                client.next().complete(peer)
                assertSame(peer, recovery.connection.toCompletableFuture().get(WAIT, TimeUnit.SECONDS))
            }
            assertEquals(2, client.calls.get())
        }
    }

    private companion object {

        private const val WAIT = 6L
    }
}
