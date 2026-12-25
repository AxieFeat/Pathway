package pathway.session.schedule

internal class ScheduleAccount {

    private var pendingBytes = 0L
    private var pendingEntries = 0
    private var heldBytes = 0L
    private var heldEntries = 0
    private var controlBytes = 0L
    private var controlEntries = 0
    private var superseded = 0L
    private var expiredReplaceable = 0L

    val usage: ScheduleUsage
        get() = ScheduleUsage(pendingBytes, pendingEntries, heldBytes, heldEntries, controlBytes, controlEntries,
                superseded, expiredReplaceable)

    fun fits(control: Boolean, bytes: Int, replacing: Int?, byteCap: Long, entryCap: Int): Boolean {
        val usedBytes = if (control) controlBytes else pendingBytes + heldBytes - controlBytes
        val usedEntries = if (control) controlEntries else pendingEntries + heldEntries - controlEntries
        val previousBytes = replacing ?: 0
        val previousEntry = if (replacing == null) 0 else 1

        return usedBytes - previousBytes <= byteCap - bytes && usedEntries - previousEntry < entryCap
    }

    fun add(record: ScheduledRecord<*>) {
        pendingBytes += record.reservedBytes
        pendingEntries++
        if (record.traffic == TrafficClass.CONTROL) {
            controlBytes += record.reservedBytes
            controlEntries++
        }
    }

    fun claim(record: ScheduledRecord<*>) {
        pendingBytes -= record.reservedBytes
        pendingEntries--
        heldBytes += record.reservedBytes
        heldEntries++
    }

    fun defer(record: ScheduledRecord<*>) {
        heldBytes -= record.reservedBytes
        heldEntries--
        pendingBytes += record.reservedBytes
        pendingEntries++
    }

    fun retirePending(record: ScheduledRecord<*>) {
        pendingBytes -= record.reservedBytes
        pendingEntries--
        retireControl(record)
    }

    fun retireHeld(record: ScheduledRecord<*>) {
        heldBytes -= record.reservedBytes
        heldEntries--
        retireControl(record)
    }

    fun supersede() {
        if (superseded < Long.MAX_VALUE) superseded++
    }

    fun expireReplaceable() {
        if (expiredReplaceable < Long.MAX_VALUE) expiredReplaceable++
    }

    private fun retireControl(record: ScheduledRecord<*>) {
        if (record.traffic == TrafficClass.CONTROL) {
            controlBytes -= record.reservedBytes
            controlEntries--
        }
    }
}
