package pathway.testkit.network

/**
 * Lifetime stream counters aggregated across all pairs in one direction. [read] equals [written] plus [queued] plus [abandoned].
 *
 * @param read Bytes read from source sockets, including encrypted transport records when TLS is in use.
 * @param written Bytes accepted by destination socket writes, not peer receipts.
 * @param queued Bytes currently retained in fixture rings.
 * @param peakQueued Highest simultaneous retained-byte count for this direction.
 * @param occupiedSlots Live ring cells, including partially written chunks.
 * @param peakSlots Most simultaneously occupied ring cells.
 * @param abandoned Local queued bytes left on a pair when that pair was terminated; never removed from a surviving stream.
 */
public data class RelayBytes(
    /**
     * Bytes consumed from source sockets.
     */
    public val read: Long,
    /**
     * Bytes accepted by destination writes; not delivery acknowledgments.
     */
    public val written: Long,
    /**
     * Bytes still buffered in this direction.
     */
    public val queued: Long,
    /**
     * High-water mark for simultaneous queued bytes.
     */
    public val peakQueued: Long,
    /**
     * Currently occupied ring slots in this direction.
     */
    public val occupiedSlots: Int,
    /**
     * Aggregate high-water mark for occupied slots.
     */
    public val peakSlots: Int,
    /**
     * Buffered bytes left only when their entire pair ended.
     */
    public val abandoned: Long,
)
