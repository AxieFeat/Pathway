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

    fun choice(heads: List<ScheduledRecord<*>?>): LaneChoice? {
        for (offset in ORDER.indices) {
            val slot = (cursor + offset) % ORDER.size
            val index = ORDER[slot]
            val record = heads[index] ?: continue
            if (record.cost <= peer && record.cost <= lanes[index]) return LaneChoice(index, slot)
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
            minimum = minOf(minimum, maxOf(peerRounds, laneRounds))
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
