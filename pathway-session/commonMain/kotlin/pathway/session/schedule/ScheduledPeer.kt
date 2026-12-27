package pathway.session.schedule

internal class ScheduledPeer<T : Any>(
    override val id: Long, val scheduler: OutboundScheduler<T>,
) : OutboundPeer<T> {

    internal val account = ScheduleAccount()
    private val limits = scheduler.limits
    private val lanes = List(TrafficClass.entries.size) { ArrayDeque<ScheduledRecord<T>>() }
    private val keyed = mutableMapOf<Long, ScheduledRecord<T>>()
    private val credit = ScheduleCredit(limits)
    private var active: ActiveSelection<T>? = null

    override var stopReason: ScheduleStop? = null
        private set

    override val usage: ScheduleUsage get() = account.usage

    val canClaim: Boolean get() = stopReason == null && active == null && lanes.any { it.isNotEmpty() }

    override fun offer(traffic: TrafficClass, value: T, reservedBytes: Int, replaceKey: Long?): ScheduleOffer {
        tick()
        if (stopReason != null) return ScheduleOffer.CLOSED
        if (reservedBytes < 0 || (replaceKey != null && traffic != TrafficClass.REPLACEABLE)) return ScheduleOffer.INVALID
        if (reservedBytes > limits.maxMessageBytes ||
                (traffic == TrafficClass.CONTROL && reservedBytes > limits.controlBytesPerPeer)) return ScheduleOffer.TOO_LARGE

        val old = replaceKey?.let(keyed::get)
        if (!scheduler.fits(this, traffic, reservedBytes, old?.reservedBytes)) return ScheduleOffer.WOULD_BLOCK
        val record = ScheduledRecord(traffic, value, reservedBytes, replaceKey, scheduler.timeSource.markNow() + limits.age(traffic))
        if (old != null) {
            check(lanes[traffic.ordinal].remove(old))
            retirePending(old)
            superseded()
        }
        lanes[traffic.ordinal].addLast(record)
        if (replaceKey != null) keyed[replaceKey] = record
        accounting { it.add(record) }

        return if (old == null) ScheduleOffer.ACCEPTED else ScheduleOffer.REPLACED
    }

    fun accrue(rounds: Long) {
        credit.accrue(rounds, heads())
    }

    fun choice(): ScheduleCredit.LaneChoice? = credit.choice(heads())
    fun roundsNeeded(): Long = credit.roundsNeeded(heads())

    fun claim(choice: ScheduleCredit.LaneChoice): ActiveSelection<T>? {
        if (!canClaim) return null
        val record = lanes[choice.index].firstOrNull() ?: return null
        if (record.deadline.hasPassedNow()) {
            tick()
            return null
        }
        lanes[choice.index].removeFirst()
        forgetKey(record)
        credit.claim(choice, record)
        accounting { it.claim(record) }
        val selected = ActiveSelection(this, record)
        active = selected

        return selected
    }

    fun defer(selection: ActiveSelection<T>): Boolean {
        if (active !== selection || selection.isHandedOff) return false
        if (selection.deadline.hasPassedNow()) {
            tick()
            return false
        }
        val record = selection.record
        active = null
        selection.revoke()
        credit.refund(record)
        val newer = record.replaceKey?.let(keyed::get)
        if (newer != null) {
            retireHeld(record)
            superseded()
        } else {
            accounting { it.defer(record) }
            lanes[record.traffic.ordinal].addFirst(record)
            record.replaceKey?.let { keyed[it] = record }
        }

        return true
    }

    fun handoff(selection: ActiveSelection<T>, bytes: Int): Boolean {
        if (active !== selection || selection.isHandedOff || bytes !in 0..selection.reservedBytes) return false
        selection.markHandedOff()

        return true
    }

    fun complete(selection: ActiveSelection<T>): Boolean {
        if (active !== selection || !selection.isHandedOff) return false
        retireActive(selection)
        if (!canClaim) credit.idle()

        return true
    }

    fun fail(selection: ActiveSelection<T>): Boolean {
        if (active !== selection) return false
        terminate(ScheduleStop.WRITE_FAILED)

        return true
    }

    fun tick() {
        if (stopReason != null) return
        val selected = active
        if (selected != null && selected.deadline.hasPassedNow()) {
            terminate(if (selected.traffic == TrafficClass.CONTROL) ScheduleStop.CONTROL_EXPIRED else ScheduleStop.ACTIVE_EXPIRED)
            return
        }
        for (traffic in TrafficClass.entries) {
            val lane = lanes[traffic.ordinal]
            while (lane.firstOrNull()?.deadline?.hasPassedNow() == true) {
                if (traffic != TrafficClass.REPLACEABLE) {
                    terminate(when (traffic) {
                        TrafficClass.CONTROL -> ScheduleStop.CONTROL_EXPIRED
                        TrafficClass.RELIABLE -> ScheduleStop.RELIABLE_EXPIRED
                        TrafficClass.BULK -> ScheduleStop.BULK_EXPIRED
                        TrafficClass.REPLACEABLE -> error("Replaceable entries are retired locally.")
                    })
                    return
                }
                retirePending(lane.removeFirst())
                accounting { it.expireReplaceable() }
            }
        }
        if (active == null && lanes.all { it.isEmpty() }) credit.idle()
    }

    override fun cancel() {
        terminate(ScheduleStop.CANCELLED)
    }

    private fun terminate(reason: ScheduleStop) {
        if (stopReason != null) return
        stopReason = reason
        active?.let(::retireActive)
        lanes.forEach { lane ->
            while (lane.isNotEmpty()) {
                retirePending(lane.removeFirst())
            }
        }
        keyed.clear()
        credit.idle()
        scheduler.forget(this)
    }

    private fun heads(): List<ScheduledRecord<T>?> = lanes.map { it.firstOrNull() }

    private fun forgetKey(record: ScheduledRecord<T>) {
        val key = record.replaceKey ?: return
        if (keyed[key] === record) keyed.remove(key)
    }

    private fun retirePending(record: ScheduledRecord<T>) {
        forgetKey(record)
        record.value = null
        accounting { it.retirePending(record) }
    }

    private fun retireHeld(record: ScheduledRecord<T>) {
        record.value = null
        accounting { it.retireHeld(record) }
    }

    private fun retireActive(selection: ActiveSelection<T>) {
        val record = selection.record
        active = null
        selection.revoke()
        retireHeld(record)
    }

    private fun superseded() {
        accounting { it.supersede() }
    }

    private inline fun accounting(action: (ScheduleAccount) -> Unit) {
        action(account)
        action(scheduler.account)
    }
}
