package pathway.session.reconnect

import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Finite limits for one acquisition episode, including its initial attempt. A later outage needs an explicit new episode.
 *
 * @param maxAttempts Upper bound on dial attempts, including the first.
 * @param initialDelay First retry's exponential ceiling.
 * @param maxDelay Largest retry ceiling after exponential growth.
 * @param attemptTimeout Maximum duration of one attempt, shortened by the remaining total deadline.
 * @param totalTimeout Maximum time for all attempts and waiting combined.
 * @throws IllegalArgumentException If a bound is invalid or cannot be expressed as whole milliseconds.
 */
public data class ReconnectPolicy @Throws(IllegalArgumentException::class) constructor(
    public val maxAttempts: Int = DEFAULT_ATTEMPTS,
    public val initialDelay: Duration = DEFAULT_INITIAL,
    public val maxDelay: Duration = DEFAULT_MAX_DELAY,
    public val attemptTimeout: Duration = DEFAULT_ATTEMPT,
    public val totalTimeout: Duration = DEFAULT_TOTAL,
) {

    init {
        require(maxAttempts in 1..MAX_ATTEMPTS) { INVALID_ATTEMPTS }
        require(listOf(initialDelay, maxDelay, attemptTimeout, totalTimeout).all { time ->
            time in 1.milliseconds..MAX_DURATION && time.inWholeMilliseconds.milliseconds == time
        }) { INVALID_DURATION }
        require(initialDelay <= maxDelay) { INVALID_DELAY }
    }

    /**
     * Computes equal jitter in [ceil(ceiling / 2), ceiling]; growth saturates, and zero-delay busy loops are impossible.
     *
     * @param failedAttempt One-based number of the attempt that failed.
     * @param jitter Offset source, called once per retry decision.
     * @return Positive delay in whole milliseconds, no larger than [maxDelay].
     * @throws IllegalArgumentException If the attempt number or injected offset is invalid.
     */
    @Throws(IllegalArgumentException::class)
    public fun delayMillis(failedAttempt: Int, jitter: ReconnectJitter): Long {
        require(failedAttempt in 1..maxAttempts) { INVALID_ATTEMPTS }
        var ceiling = initialDelay.inWholeMilliseconds
        repeat(failedAttempt - 1) { ceiling = minOf(maxDelay.inWholeMilliseconds, ceiling * 2) }
        val half = ceiling / 2
        val offset = jitter.offset(half)
        require(offset in 0..half) { INVALID_JITTER }

        return ceiling - half + offset
    }

    private companion object {

        private const val DEFAULT_ATTEMPTS = 5
        private const val MAX_ATTEMPTS = 32
        private const val INVALID_ATTEMPTS = "The attempt count is outside its finite range."
        private const val INVALID_DURATION = "Reconnect durations must be whole milliseconds between one millisecond and one day."
        private const val INVALID_DELAY = "The initial retry ceiling must not exceed the maximum."
        private const val INVALID_JITTER = "The jitter source returned an offset outside the requested interval."
        private val MAX_DURATION = 1.days
        private val DEFAULT_INITIAL = 200.milliseconds
        private val DEFAULT_MAX_DELAY = 3.seconds
        private val DEFAULT_ATTEMPT = 5.seconds
        private val DEFAULT_TOTAL = 20.seconds
    }
}
