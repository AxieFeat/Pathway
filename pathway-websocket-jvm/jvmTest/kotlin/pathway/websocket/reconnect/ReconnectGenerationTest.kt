package pathway.websocket.reconnect

import java.net.ConnectException
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLHandshakeException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import pathway.session.reconnect.ReconnectFailure
import pathway.session.reconnect.ReconnectPolicy
import pathway.session.reconnect.ReconnectStop

internal class ReconnectGenerationTest {

    @Test
    fun anOldTicketCannotPublishOrCancelANewerPeer() {
        val client = ControlledDialer()
        val controller = JvmReconnectController(client, client.target)
        controller.use {
            val old = controller.open()
            val first = client.next()
            old.cancel()
            val new = controller.open()
            val second = client.next()
            assertEquals(1, first.cancellations.get())
            val stale = ObservedPeer()
            first.complete(stale)
            assertEquals(1, stale.cancellations.get())
            old.cancel()
            assertEquals(0, second.cancellations.get())
            val current = ObservedPeer()
            second.complete(current)
            assertSame(current, new.connection.toCompletableFuture().get(WAIT, TimeUnit.SECONDS))
            controller.close()
            assertFailsWith<IllegalStateException> { controller.open() }
            assertEquals(0, current.cancellations.get())
        }
    }

    @Test
    fun anAttemptDeadlineCancelsTheNativeDialAndLateSuccessIsDisposed() {
        val client = ControlledDialer()
        val policy = ReconnectPolicy(2, 20.milliseconds, 20.milliseconds, 350.milliseconds, 4.seconds)
        JvmReconnectController(client, client.target, policy) { 0 }.use { controller ->
            val ticket = controller.open()
            val first = client.next()
            val second = client.next()
            assertEquals(1, first.cancellations.get())
            val late = ObservedPeer()
            first.complete(late)
            assertEquals(1, late.cancellations.get())
            second.completeExceptionally(ConnectException("Link unavailable"))
            val error = assertFailsWith<ExecutionException> { ticket.connection.toCompletableFuture().get(WAIT, TimeUnit.SECONDS) }
            val end = assertIs<ReconnectException>(error.cause)
            assertEquals(ReconnectStop.ATTEMPTS_EXHAUSTED, end.reason)
            assertEquals(2, end.attempts)
        }
    }

    @Test
    fun totalDeadlineDoesNotConsumeAnExtraAttemptAndTrustWinsOverTransientWrappers() {
        val client = ControlledDialer()
        val policy = ReconnectPolicy(8, 2.seconds, 3.seconds, 2.seconds, 250.milliseconds)
        JvmReconnectController(client, client.target, policy) { upper -> upper }.use { controller ->
            val ticket = controller.open()
            client.next().completeExceptionally(ConnectException("Unavailable"))
            val error = assertFailsWith<ExecutionException> { ticket.connection.toCompletableFuture().get(WAIT, TimeUnit.SECONDS) }
            assertEquals(ReconnectStop.TOTAL_DEADLINE, assertIs<ReconnectException>(error.cause).reason)
            assertEquals(1, client.calls.get())
            val retry = controller.open()
            val wrapped = ConnectException("Outer wrapper").also { cause -> cause.initCause(SSLHandshakeException("Not trusted")) }
            client.next().completeExceptionally(wrapped)
            val refused = assertFailsWith<ExecutionException> { retry.connection.toCompletableFuture().get(WAIT, TimeUnit.SECONDS) }
            val stop = assertIs<ReconnectException>(refused.cause)
            assertEquals(ReconnectFailure.TRUST, stop.failure)
            assertTrue(stop.cause === wrapped)
            assertEquals(2, client.calls.get())
        }
    }

    @Test
    fun cancellingBackoffInvalidatesItsWakeWithoutCancellingTheNextEpisode() {
        val client = ControlledDialer()
        val policy = ReconnectPolicy(4, 100.milliseconds, 100.milliseconds, 3.seconds, 6.seconds)
        JvmReconnectController(client, client.target, policy) { upper -> upper }.use { controller ->
            val prior = controller.open()
            client.next().completeExceptionally(ConnectException("Disconnected"))
            prior.cancel()
            val next = controller.open()
            val active = client.next()
            // Run a marker on the same real timer after the old wait became due; no third dial may have appeared.
            ReconnectTimers.clock.schedule({}, 220, TimeUnit.MILLISECONDS).get(WAIT, TimeUnit.SECONDS)
            assertEquals(2, client.calls.get())
            assertEquals(0, active.cancellations.get())
            val peer = ObservedPeer()
            active.complete(peer)
            assertSame(peer, next.connection.toCompletableFuture().get(WAIT, TimeUnit.SECONDS))
        }
    }

    @Test
    fun invalidJitterStopsAndRefundsTheControllerWithoutAnotherDial() {
        val client = ControlledDialer()
        JvmReconnectController(client, client.target, ReconnectPolicy()) { upper -> upper + 1 }.use { controller ->
            val ticket = controller.open()
            client.next().completeExceptionally(ConnectException("Down"))
            val error = assertFailsWith<ExecutionException> { ticket.connection.toCompletableFuture().get(WAIT, TimeUnit.SECONDS) }
            assertEquals(ReconnectStop.PERMANENT_FAILURE, assertIs<ReconnectException>(error.cause).reason)
            assertEquals(1, client.calls.get())
            val again = controller.open()
            val peer = ObservedPeer()
            client.next().complete(peer)
            assertSame(peer, again.connection.toCompletableFuture().get(WAIT, TimeUnit.SECONDS))
        }
    }

    private companion object {

        private const val WAIT = 6L
    }
}
