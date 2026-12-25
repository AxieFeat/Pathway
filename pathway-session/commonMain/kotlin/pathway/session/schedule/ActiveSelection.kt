package pathway.session.schedule

import kotlin.time.TimeMark

internal class ActiveSelection<T : Any>(peer: ScheduledPeer<T>, record: ScheduledRecord<T>) : Selection<T> {

    private var attachment: Attachment<T>? = Attachment(peer, record)

    override val traffic: TrafficClass = record.traffic
    override val reservedBytes: Int = record.reservedBytes
    override val deadline: TimeMark = record.deadline
    override val peer: OutboundPeer<T> get() = live().peer
    override val value: T get() = checkNotNull(live().record.value) { NO_VALUE }

    internal val record: ScheduledRecord<T> get() = live().record
    internal val isHandedOff: Boolean get() = live().handedOff

    override fun defer(): Boolean = attachment?.peer?.defer(this) ?: false

    override fun handedOff(actualBytes: Int): Boolean = attachment?.peer?.handoff(this, actualBytes) ?: false

    override fun complete(): Boolean = attachment?.peer?.complete(this) ?: false

    override fun fail(): Boolean = attachment?.peer?.fail(this) ?: false

    fun markHandedOff() {
        val active = live()
        active.handedOff = true
        active.record.value = null
    }

    fun revoke() {
        attachment = null
    }

    private fun live(): Attachment<T> = checkNotNull(attachment) { REVOKED }

    private class Attachment<T : Any>(val peer: ScheduledPeer<T>, val record: ScheduledRecord<T>) {

        var handedOff = false
    }

    private companion object {

        private const val REVOKED = "The selected value has been retired."
        private const val NO_VALUE = "The value was handed to the writer."
    }
}
