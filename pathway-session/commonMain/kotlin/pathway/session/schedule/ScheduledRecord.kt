package pathway.session.schedule

import kotlin.time.TimeMark

internal class ScheduledRecord<T : Any>(
    val traffic: TrafficClass, value: T, val reservedBytes: Int, val replaceKey: Long?, val deadline: TimeMark,
) {

    var value: T? = value

    val cost: Long get() = maxOf(1, reservedBytes).toLong()
}
