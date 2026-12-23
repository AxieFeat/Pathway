package pathway.session.reconnect

/**
 * Supplies scheduling variation, not secrets. Tests can return deterministic offsets.
 */
public fun interface ReconnectJitter {

    /**
     * Chooses an offset, in milliseconds, between zero and the supplied upper bound, inclusive.
     *
     * @param maximumInclusive Largest permitted offset (may be zero).
     * @return Offset inside the stated interval.
     */
    public fun offset(maximumInclusive: Long): Long
}
