package pathway.testkit.network

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * One-way propagation and egress pacing for one connection. Rates count opaque TCP-stream bytes, not IP or link-layer overhead.
 * Jitter follows the fixed cycle minus, zero, plus, zero on successive logical byte windows, irrespective of how a read is split.
 * Ordered delivery can compress jitter; scheduler and socket delays can only add to a window's own eligibility time.
 *
 * @param latency Base one-way delay before bytes become eligible to be written.
 * @param variation Maximum one-way displacement around [latency].
 * @param bytesPerSecond Maximum stream rate, with at most one [RelayConfig.chunkBytes] of burst tolerance; null leaves it unpaced.
 * @param phase Starting index in the four-window variation cycle.
 *
 * @throws IllegalArgumentException If a delay, rate or phase is outside its supported range.
 */
public data class RelayShape @Throws(IllegalArgumentException::class) constructor(
    /**
     * Base one-way propagation delay.
     */
    public val latency: Duration = Duration.ZERO,
    /**
     * Maximum displacement in the deterministic four-window delay cycle.
     */
    public val variation: Duration = Duration.ZERO,
    /**
     * Stream byte rate per connection in this direction; null leaves it unpaced.
     */
    public val bytesPerSecond: Long? = null,
    /**
     * Initial position in the deterministic variation cycle.
     */
    public val phase: Int = 0,
) {

    init {
        require(latency in Duration.ZERO..MAX_LATENCY && variation in Duration.ZERO..latency) { "Invalid one-way delay." }
        require(bytesPerSecond == null || bytesPerSecond in 1..MAX_RATE) { "Invalid stream rate." }
        require(phase in 0 until PATTERN) { "Phase must identify one of the four variation steps." }
    }

    internal fun delayAt(window: Long): Long {
        val offset = when (((window + phase) % PATTERN).toInt()) {
            0 -> -variation.inWholeNanoseconds
            2 -> variation.inWholeNanoseconds
            else -> 0L
        }

        return latency.inWholeNanoseconds + offset
    }

    internal fun spacingAfter(bytes: Int): Long {
        val rate = bytesPerSecond ?: return 0L

        return (bytes.toLong() * NANOS_PER_SECOND + rate - 1L) / rate
    }

    private companion object {

        private val MAX_LATENCY = 30.seconds
        private const val MAX_RATE = 1_000_000_000L
        private const val NANOS_PER_SECOND = 1_000_000_000L
        private const val PATTERN = 4
    }
}
