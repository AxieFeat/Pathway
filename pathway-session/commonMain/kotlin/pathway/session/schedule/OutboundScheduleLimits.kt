package pathway.session.schedule

import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import pathway.session.SessionLimits

/**
 * Byte reservations and entry quotas owned by one serialized scheduler. Control and other traffic have independent
 * hard shares at both peer and group level; neither can exhaust the other's reservation.
 *
 * @property maxPeers Maximum simultaneously admitted peers.
 * @property groupBytes Total reserved wire bytes, including held selections.
 * @property groupEntries Total admitted entries, including empty and held entries.
 * @property peerBytes Total reserved wire bytes for one peer.
 * @property peerEntries Total admitted entries per peer.
 * @property controlBytesPerPeer Dedicated hard control byte share, also reserved across the whole group.
 * @property controlEntriesPerPeer Dedicated hard control entry share.
 * @property maxMessageBytes Largest single wire reservation; control is further limited by its share.
 * @property controlAge Maximum local residence from original admission through completion or terminal refusal.
 * @property reliableAge Maximum residence for ordinary reliable entries.
 * @property replaceableAge Residence of a replaceable entry before it becomes obsolete.
 * @property bulkAge Maximum local residence for reliable bulk entries.
 * @property quantumBytes Base byte credit per ready arbitration round.
 * @throws IllegalArgumentException If a limit is invalid or a noncontrol message cannot fit its hard share.
 */
public data class OutboundScheduleLimits @Throws(IllegalArgumentException::class) constructor(
    public val maxPeers: Int = 64,
    public val groupBytes: Long = 8_388_608L,
    public val groupEntries: Int = 4_096,
    public val peerBytes: Int = 262_144,
    public val peerEntries: Int = 64,
    public val controlBytesPerPeer: Int = 16_384,
    public val controlEntriesPerPeer: Int = 4,
    public val maxMessageBytes: Int = SessionLimits.MAX_MESSAGE_BYTES,
    public val controlAge: Duration = 200.milliseconds,
    public val reliableAge: Duration = 2.seconds,
    public val replaceableAge: Duration = 200.milliseconds,
    public val bulkAge: Duration = 5.seconds,
    public val quantumBytes: Int = 4_096,
) {

    internal val groupControlBytes: Long = controlBytesPerPeer.toLong() * maxPeers
    internal val groupControlEntries: Long = controlEntriesPerPeer.toLong() * maxPeers

    init {
        require(maxPeers in 1..1_024 && maxMessageBytes in 1..SessionLimits.MAX_MESSAGE_BYTES)
        require(peerBytes > 0 && peerEntries > 0 && groupBytes > 0L && groupEntries > 0)
        require(controlBytesPerPeer in 1 until peerBytes && controlEntriesPerPeer in 1 until peerEntries)
        require(groupControlBytes in 1L until groupBytes && groupControlEntries in 1L until groupEntries.toLong())
        require(peerBytes - controlBytesPerPeer >= maxMessageBytes && groupBytes - groupControlBytes >= maxMessageBytes)
        require(quantumBytes in 1..SessionLimits.MAX_MESSAGE_BYTES)
        require(controlAge.isPositive() && controlAge <= 200.milliseconds)
        require(listOf(reliableAge, replaceableAge, bulkAge).all { it.isPositive() && it <= 1.days })
    }

    internal fun age(traffic: TrafficClass): Duration = when (traffic) {
        TrafficClass.CONTROL -> controlAge
        TrafficClass.RELIABLE -> reliableAge
        TrafficClass.REPLACEABLE -> replaceableAge
        TrafficClass.BULK -> bulkAge
    }
}
