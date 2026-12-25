package pathway.session.schedule

import kotlin.time.TimeMark

/**
 * One exclusive owner selection, charged until a local writer terminal observation or explicit terminal cancellation.
 * The owner must assign any application sequence only after selection; a stamped candidate must not be deferred.
 */
public interface Selection<T : Any> {

    /**
     * Exact peer of this live selection; throws once it has been revoked.
     */
    public val peer: OutboundPeer<T>

    /**
     * Immutable unhanded value; throws after handoff or revocation.
     */
    public val value: T

    /**
     * Admission class, unchanged throughout the selection.
     */
    public val traffic: TrafficClass

    /**
     * Original conservative wire reservation.
     */
    public val reservedBytes: Int

    /**
     * Original monotonic admission deadline, carried unchanged to the writer.
     */
    public val deadline: TimeMark

    /**
     * Returns only a genuinely unstamped, unhanded selection to pending service with its original age.
     * If there is a newer same-key pending value, the old replaceable value becomes obsolete on return.
     *
     * @return False for a stale or handed-off selection.
     */
    public fun defer(): Boolean

    /**
     * Records actual accepted writer ownership, drops the value reference, and retains the original byte reservation.
     * The owner must check the encoded size before the native offer and call this only after local acceptance.
     *
     * @param actualBytes Exact accepted wire size.
     * @return False if stale, already handed off, or outside the reservation.
     */
    public fun handedOff(actualBytes: Int): Boolean

    /**
     * Refunds a handed-off selection only on actual local completion, never remote acknowledgement.
     * The owner should observe completed writer tickets before advancing its arbitration deadlines.
     *
     * @return False if stale or not handed off.
     */
    public fun complete(): Boolean

    /**
     * Closes this peer on a failed selected writer operation and retires all its reservations.
     *
     * @return False for an already retired selection.
     */
    public fun fail(): Boolean
}
