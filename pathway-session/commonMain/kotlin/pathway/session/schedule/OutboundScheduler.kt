package pathway.session.schedule

import kotlin.time.TimeSource

/**
 * Bounded, protocol-neutral arbitration of immutable unstamped values under one serialized owner.
 * The application encodes and assigns any sequence after selection, never from a scheduler callback.
 * Only peers with an available writer belong in [claimNext]'s ready set. Credit is local, not throughput or delivery.
 *
 * @param T Caller-immutable value type, not a pre-assigned reliable wire sequence.
 * @param limits Explicit group, peer, classification and residence bounds.
 * @param timeSource Monotonic owner time, normally the platform monotonic clock.
 */
public class OutboundScheduler<T : Any>(
    public val limits: OutboundScheduleLimits = OutboundScheduleLimits(),
    internal val timeSource: TimeSource = TimeSource.Monotonic,
) {

    private val peers = LinkedHashMap<Long, ScheduledPeer<T>>()
    internal val account = ScheduleAccount()

    private var nextId = 1L
    private var resumeAt = 1L
    private var closed = false

    /**
     * Combined local reservation, including all held native handoffs until owner terminal observation.
     */
    public val usage: ScheduleUsage get() = account.usage

    /**
     * Admits a new empty peer under this owner's finite group capacity.
     *
     * @return New peer, or null when capacity is exhausted or the scheduler is closed.
     */
    public fun tryOpen(): OutboundPeer<T>? {
        if (closed || peers.size >= limits.maxPeers || nextId == Long.MAX_VALUE) return null
        val peer = ScheduledPeer(nextId++, this)
        peers[peer.id] = peer

        return peer
    }

    /**
     * Claims at most one ready peer's next eligible value. Registration and rotating class order are stable,
     * independent of the ready set's iteration order. Empty credit rounds are advanced arithmetically.
     *
     * @param ready Peer handles whose application writer can accept a new selection.
     * @return Exclusive selection, or null if no live ready value is present.
     * @throws IllegalArgumentException If a handle belongs to another scheduler.
     */
    @Throws(IllegalArgumentException::class)
    public fun claimNext(ready: Set<OutboundPeer<T>>): Selection<T>? {
        require(ready.all { it is ScheduledPeer<*> && it.scheduler === this }) { "Foreign outbound peer." }
        tick()
        if (closed || peers.isEmpty()) return null
        val ordered = peers.values.toList()
        val split = ordered.indexOfFirst { it.id >= resumeAt }.let { if (it < 0) 0 else it }
        // Keep the peer snapshot and rotated membership checks, but do not copy two slices and concatenate them.
        val candidates = ArrayList<ScheduledPeer<T>>()
        var index = split
        repeat(ordered.size) {
            val peer = ordered[index]
            if (peer in ready && peer.canClaim) candidates.add(peer)
            index++
            if (index == ordered.size) index = 0
        }
        // Ready membership may retire or select an already visited peer. Keep only still claimable
        // members of the original snapshot, before their credit or the rotating cursor can change.
        candidates.removeAll { !it.canClaim }
        if (candidates.isEmpty()) return null
        candidates.forEach { it.accrue(1L) }
        val chosen = eligible(candidates) ?: run {
            val rounds = candidates.minOf { it.roundsNeeded() }
            check(rounds in 1 until Long.MAX_VALUE) { "No finite byte credit for an admitted entry." }
            candidates.forEach { it.accrue(rounds) }
            checkNotNull(eligible(candidates))
        }
        val (peer, choice) = chosen
        val selection = peer.claim(choice) ?: return null
        resumeAt = peer.id + 1L

        return selection
    }

    /**
     * Advances local deadlines even when no writer is ready. Owners should observe terminal writer tickets first.
     */
    public fun tick() {
        peers.values.toList().forEach { it.tick() }
    }

    /**
     * Stops future peer admissions and immediately revokes all current reservations. No payload is replayed.
     */
    public fun close() {
        if (closed) return
        closed = true
        peers.values.toList().forEach { it.cancel() }
    }

    internal fun fits(peer: ScheduledPeer<T>, traffic: TrafficClass, bytes: Int, replacing: Int?): Boolean {
        val control = traffic == TrafficClass.CONTROL
        val localBytes = if (control) limits.controlBytesPerPeer else limits.peerBytes - limits.controlBytesPerPeer
        val localEntries = if (control) limits.controlEntriesPerPeer else limits.peerEntries - limits.controlEntriesPerPeer
        val totalBytes = if (control) limits.groupControlBytes else limits.groupBytes - limits.groupControlBytes
        val totalEntries = if (control) limits.groupControlEntries.toInt() else limits.groupEntries - limits.groupControlEntries.toInt()
        return peer.account.fits(control, bytes, replacing, localBytes.toLong(), localEntries) &&
                account.fits(control, bytes, replacing, totalBytes, totalEntries)
    }

    internal fun forget(peer: ScheduledPeer<T>) {
        if (peers[peer.id] === peer) peers.remove(peer.id)
    }

    private fun eligible(candidates: List<ScheduledPeer<T>>): Pair<ScheduledPeer<T>, ScheduleCredit.LaneChoice>? =
        candidates.firstNotNullOfOrNull { peer -> peer.choice()?.let { peer to it } }
}
