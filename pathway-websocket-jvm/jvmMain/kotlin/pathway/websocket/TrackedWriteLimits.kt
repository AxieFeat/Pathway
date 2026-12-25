package pathway.websocket

/**
 * Separate endpoint credit for tracked data-frame storage. A peer can reserve only one tracked write at a time.
 *
 * @property maxDetachedBytes Maximum combined byte credit from acceptance through exact engine callback or endpoint stop.
 * @property maxDetachedWrites Maximum combined write slots, including empty payloads.
 * @throws IllegalArgumentException If a bound is not positive.
 */
public data class TrackedWriteLimits @Throws(IllegalArgumentException::class) constructor(
    public val maxDetachedBytes: Long = 8_388_608L,
    public val maxDetachedWrites: Int = 64,
) {

    init {
        require(maxDetachedBytes > 0L && maxDetachedWrites > 0) { "Tracked writer bounds must be positive." }
    }
}
