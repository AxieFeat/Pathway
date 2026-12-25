package pathway.session.schedule

/**
 * Immutable local accounting of conservative wire reservations, not caller object-graph size or native/TLS memory.
 *
 * @property pendingBytes Bytes reserved for unclaimed entries.
 * @property pendingEntries Count of unclaimed entries, including zero-byte entries.
 * @property heldBytes Bytes conservatively reserved by a claimed or handed-off selection.
 * @property heldEntries Count of held selections.
 * @property controlBytes Reserved control bytes across pending and held.
 * @property controlEntries Count of control entries across pending and held.
 * @property superseded Number of obsolete pending values replaced since this owner began.
 * @property expiredReplaceable Number of expired unclaimed replaceable entries retired.
 */
public data class ScheduleUsage(
    public val pendingBytes: Long, public val pendingEntries: Int, public val heldBytes: Long, public val heldEntries: Int,
    public val controlBytes: Long, public val controlEntries: Int, public val superseded: Long, public val expiredReplaceable: Long,
) {

    /**
     * Combined local reservation.
     */
    public val retainedBytes: Long get() = pendingBytes + heldBytes

    /**
     * Combined count, including held empty entries.
     */
    public val retainedEntries: Int get() = pendingEntries + heldEntries
}
