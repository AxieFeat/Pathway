package pathway.session.reconnect

/**
 * Owner-confined, deterministic policy for acquiring one fresh connection. It stores no socket, payload or application intent.
 * Supply an elapsed monotonic time only from the owning scheduler; no platform clock, network or random source is required here.
 *
 * @param policy Attempt, elapsed and backoff limits.
 * @param jitter Offset source for retry delays. It must not block or call back into this instance.
 */
public class ReconnectEpisode(private val policy: ReconnectPolicy, private val jitter: ReconnectJitter) {

    /**
     * Current command. The first call to [poll] makes the initial attempt immediately eligible.
     */
    public var step: ReconnectStep = ReconnectStep.Waiting(0)
        private set

    /**
     * Number of attempts actually issued, including the initial attempt.
     */
    public var attempts: Int = 0
        private set

    private var lastMillis = 0L

    /**
     * Advances due timers. A late wake never creates attempts for missed time slots.
     *
     * @param elapsedMillis Nondecreasing milliseconds since this episode began.
     * @return Command to enact or the unchanged active command.
     * @throws IllegalArgumentException If active time moves backward or jitter violates its bounds.
     */
    @Throws(IllegalArgumentException::class)
    public fun poll(elapsedMillis: Long): ReconnectStep {
        if (step is ReconnectStep.Finished) return step
        observe(elapsedMillis)
        if (elapsedMillis >= policy.totalTimeout.inWholeMilliseconds) return finish(ReconnectStop.TOTAL_DEADLINE)

        when (val current = step) {
            is ReconnectStep.Attempt -> if (elapsedMillis >= current.expiresAtMillis) retry(elapsedMillis)
            is ReconnectStep.Waiting -> if (elapsedMillis >= current.atMillis) {
                attempts++
                val end = minOf(elapsedMillis + policy.attemptTimeout.inWholeMilliseconds, policy.totalTimeout.inWholeMilliseconds)
                step = ReconnectStep.Attempt(attempts, end)
            }
            is ReconnectStep.Finished -> return current
        }

        return step
    }

    /**
     * Accepts a fresh native connection only before both deadlines and only for the exact active attempt.
     *
     * @param attempt Identity token captured when the dial started.
     * @param elapsedMillis Elapsed monotonic time at completion.
     * @return True only when the caller can transfer that peer. The caller must close a rejected late peer.
     * @throws IllegalArgumentException If active time moves backward or jitter violates its bounds.
     */
    @Throws(IllegalArgumentException::class)
    public fun connected(attempt: ReconnectStep.Attempt, elapsedMillis: Long): Boolean {
        if (step !== attempt || poll(elapsedMillis) !== attempt) return false
        finish(ReconnectStop.CONNECTED)

        return true
    }

    /**
     * Ends an active attempt with an explicit failure classification. Foreign or stale callbacks have no effect, even on the clock.
     *
     * @param attempt Token from the failed dial.
     * @param failure Transport policy classification.
     * @param elapsedMillis Elapsed monotonic time at failure.
     * @return Current command after applying this event.
     * @throws IllegalArgumentException If active time moves backward or jitter violates its bounds.
     */
    @Throws(IllegalArgumentException::class)
    public fun failed(attempt: ReconnectStep.Attempt, failure: ReconnectFailure, elapsedMillis: Long): ReconnectStep {
        if (step !== attempt) return step
        observe(elapsedMillis)
        if (!failure.retryable) return finish(if (failure == ReconnectFailure.CANCELLED) ReconnectStop.CANCELLED else ReconnectStop.PERMANENT_FAILURE)
        if (elapsedMillis >= policy.totalTimeout.inWholeMilliseconds) return finish(ReconnectStop.TOTAL_DEADLINE)

        return retry(elapsedMillis)
    }

    /**
     * Stops this episode without retry or reviving an already terminal outcome.
     */
    public fun cancel() {
        if (step !is ReconnectStep.Finished) finish(ReconnectStop.CANCELLED)
    }

    private fun retry(now: Long): ReconnectStep {
        if (attempts >= policy.maxAttempts) return finish(ReconnectStop.ATTEMPTS_EXHAUSTED)
        val delay = policy.delayMillis(attempts, jitter)
        step = ReconnectStep.Waiting(minOf(now + delay, policy.totalTimeout.inWholeMilliseconds))

        return step
    }

    private fun observe(now: Long) {
        require(now >= lastMillis) { BACKWARD_TIME }
        lastMillis = now
    }

    private fun finish(reason: ReconnectStop): ReconnectStep {
        step = ReconnectStep.Finished(reason)

        return step
    }

    private companion object {

        private const val BACKWARD_TIME = "Elapsed episode time must never move backward."
    }
}
