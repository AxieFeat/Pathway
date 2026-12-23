package pathway.session.reconnect

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.milliseconds

internal class ReconnectEpisodeTest {

    private val low = ReconnectJitter { 0 }
    private val high = ReconnectJitter { bound -> bound }
    private val policy = ReconnectPolicy(4, 5.milliseconds, 12.milliseconds, 10.milliseconds, 60.milliseconds)

    @Test
    fun oddCeilingsDoubleThenSaturateWithoutZeroDelay() {
        assertEquals(listOf(3L, 5L, 6L, 6L), (1..4).map { attempt -> policy.delayMillis(attempt, low) })
        assertEquals(listOf(5L, 10L, 12L, 12L), (1..4).map { attempt -> policy.delayMillis(attempt, high) })
        assertEquals(1L, policy.copy(initialDelay = 1.milliseconds).delayMillis(1, low))
        assertFailsWith<IllegalArgumentException> { policy.delayMillis(0, low) }
        assertFailsWith<IllegalArgumentException> { policy.delayMillis(1) { upper -> upper + 1 } }
    }

    @Test
    fun lateSuccessAndOldForeignPermitsCannotReplaceANewAttempt() {
        val episode = ReconnectEpisode(policy, low)
        val first = assertIs<ReconnectStep.Attempt>(episode.poll(0))
        assertFalse(episode.connected(first, first.expiresAtMillis))
        assertEquals(13L, assertIs<ReconnectStep.Waiting>(episode.step).atMillis)
        val second = assertIs<ReconnectStep.Attempt>(episode.poll(13))
        val foreign = assertIs<ReconnectStep.Attempt>(ReconnectEpisode(policy, low).poll(0))
        assertFalse(episode.connected(first, 1_000))
        assertSame(second, episode.failed(foreign, ReconnectFailure.TRUST, 0))
        assertTrue(episode.connected(second, 14))
        episode.cancel()
        assertEquals(ReconnectStop.CONNECTED, assertIs<ReconnectStep.Finished>(episode.poll(99)).reason)
    }

    @Test
    fun exhaustedAttemptsCannotDialOrTransitionAgain() {
        val episode = ReconnectEpisode(policy.copy(maxAttempts = 2), low)
        val first = assertIs<ReconnectStep.Attempt>(episode.poll(0))
        val wait = assertIs<ReconnectStep.Waiting>(episode.failed(first, ReconnectFailure.TRANSIENT, 1))
        assertEquals(4L, wait.atMillis)
        assertSame(wait, episode.poll(3))
        val second = assertIs<ReconnectStep.Attempt>(episode.poll(4))
        assertEquals(2, second.number)
        assertEquals(ReconnectStop.ATTEMPTS_EXHAUSTED, assertIs<ReconnectStep.Finished>(episode.poll(14)).reason)
        assertEquals(2, episode.attempts)
    }

    @Test
    fun deadlineWinsAtItsExactBoundaryWithoutStartingAnotherDial() {
        val episode = ReconnectEpisode(policy.copy(totalTimeout = 12.milliseconds), high)
        val first = assertIs<ReconnectStep.Attempt>(episode.poll(4))
        assertEquals(12L, first.expiresAtMillis)
        val waiting = assertIs<ReconnectStep.Waiting>(episode.failed(first, ReconnectFailure.BUSY, 8))
        assertEquals(12L, waiting.atMillis)
        assertEquals(ReconnectStop.TOTAL_DEADLINE, assertIs<ReconnectStep.Finished>(episode.poll(12)).reason)
        assertEquals(1, episode.attempts)
        val late = ReconnectEpisode(policy, low)
        assertEquals(ReconnectStop.TOTAL_DEADLINE, assertIs<ReconnectStep.Finished>(late.poll(Long.MAX_VALUE)).reason)
        assertEquals(0, late.attempts)
    }

    @Test
    fun permanentFailureAndCancellationFenceRaceCallbacks() {
        val episode = ReconnectEpisode(policy, low)
        val attempt = assertIs<ReconnectStep.Attempt>(episode.poll(1))
        assertFailsWith<IllegalArgumentException> { episode.poll(0) }
        assertEquals(ReconnectStop.PERMANENT_FAILURE, assertIs<ReconnectStep.Finished>(episode.failed(attempt, ReconnectFailure.TRUST, 2)).reason)
        assertFalse(episode.connected(attempt, 2))
        val cancelled = ReconnectEpisode(policy, high)
        val pending = assertIs<ReconnectStep.Attempt>(cancelled.poll(0))
        cancelled.cancel()
        assertSame(cancelled.step, cancelled.failed(pending, ReconnectFailure.TRANSIENT, 5))
        assertFalse(cancelled.connected(pending, 9))
        assertEquals(ReconnectStop.CANCELLED, assertIs<ReconnectStep.Finished>(cancelled.step).reason)
    }

    @Test
    fun retryableCloseStatusesAreAllowlistedInsteadOfGuessing() {
        for (code in listOf(1001, 1006, 1011, 1012, 1013, 1014)) {
            assertTrue(ReconnectFailure.fromCloseStatus(code).retryable, "$code should permit explicit recovery")
        }
        for (code in listOf(-1, 1000, 1002, 1003, 1007, 1008, 1009, 1010, 1015, 4000, 4999)) {
            assertFalse(ReconnectFailure.fromCloseStatus(code).retryable, "$code must not trigger a retry")
        }
    }

    @Test
    fun invalidDurationsCountsAndCeilingsCannotCreateAnUnboundedPolicy() {
        assertFailsWith<IllegalArgumentException> { policy.copy(maxAttempts = 0) }
        assertFailsWith<IllegalArgumentException> { policy.copy(maxAttempts = 33) }
        assertFailsWith<IllegalArgumentException> { policy.copy(initialDelay = 50.microseconds) }
        assertFailsWith<IllegalArgumentException> { policy.copy(initialDelay = 20.milliseconds) }
        assertFailsWith<IllegalArgumentException> { policy.copy(totalTimeout = 2.days) }
    }
}
