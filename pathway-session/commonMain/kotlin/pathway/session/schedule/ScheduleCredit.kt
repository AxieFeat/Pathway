package pathway.session.schedule

internal class ScheduleCredit(private val limits: OutboundScheduleLimits) {

    private var peer = 0L
    private val lanes = LongArray(TrafficClass.entries.size)
    private var cursor = 0

    fun accrue(rounds: Long, heads: List<ScheduledRecord<*>?>) {
        peer = minOf(peerCap(), peer + rounds * limits.quantumBytes)
        for (index in heads.indices) {
            lanes[index] = if (heads[index] == null) 0L else minOf(laneCap(index), lanes[index] + rounds * laneQuantum(index))
        }
    }

    fun choice(heads: List<ScheduledRecord<*>?>): LaneChoice? = choiceAt(heads, 0L)

    private fun choiceAt(heads: List<ScheduledRecord<*>?>, rounds: Long): LaneChoice? {
        val available = minOf(peerCap(), peer + rounds * limits.quantumBytes)
        for (offset in ORDER.indices) {
            val slot = (cursor + offset) % ORDER.size
            val index = ORDER[slot]
            val record = heads[index] ?: continue
            val lane = minOf(laneCap(index), lanes[index] + rounds * laneQuantum(index))
            if (record.cost > lane) continue

            // A ready class keeps its weighted turn while waiting for shared byte credit; cheaper classes
            // cannot spend that credit forever and starve a maximum-size frame on this same peer.
            return if (record.cost <= available) LaneChoice(index, slot) else null
        }
        return null
    }

    // Jump over empty credit rounds in one bounded scan instead of repeatedly polling all peers.
    fun roundsNeeded(heads: List<ScheduledRecord<*>?>): Long {
        var minimum = Long.MAX_VALUE
        for (index in heads.indices) {
            val record = heads[index] ?: continue
            val peerRounds = roundsFor(record.cost - peer, limits.quantumBytes.toLong())
            val laneRounds = roundsFor(record.cost - lanes[index], laneQuantum(index))
            val rounds = maxOf(peerRounds, laneRounds)
            // An earlier class can become ready as credit advances. Test only the finite head thresholds,
            // not every intervening quantum, and select the earliest threshold permitting the actual next turn.
            if (rounds < minimum && choiceAt(heads, rounds) != null) minimum = rounds
        }
        return minimum
    }

    fun claim(choice: LaneChoice, record: ScheduledRecord<*>) {
        peer -= record.cost
        lanes[choice.index] -= record.cost
        cursor = (choice.slot + 1) % ORDER.size
    }

    fun refund(record: ScheduledRecord<*>) {
        peer = minOf(peerCap(), peer + record.cost)
        val index = record.traffic.ordinal
        lanes[index] = minOf(laneCap(index), lanes[index] + record.cost)
    }

    fun idle() {
        peer = 0L
        lanes.fill(0L)
    }

    private fun peerCap(): Long = limits.maxMessageBytes.toLong() + limits.quantumBytes
    private fun laneQuantum(index: Int): Long = limits.quantumBytes.toLong() * WEIGHTS[index]
    private fun laneCap(index: Int): Long = limits.maxMessageBytes.toLong() + laneQuantum(index)
    private fun roundsFor(shortage: Long, quantum: Long): Long = if (shortage <= 0L) 0L else (shortage - 1L) / quantum + 1L

    internal data class LaneChoice(val index: Int, val slot: Int)

    private companion object {

        private val WEIGHTS = intArrayOf(4, 2, 1, 1)
        private val ORDER = intArrayOf(0, 0, 0, 0, 1, 1, 2, 3)
    }
}
