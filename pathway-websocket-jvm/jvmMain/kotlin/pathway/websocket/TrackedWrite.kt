package pathway.websocket

import kotlin.time.TimeMark

internal class TrackedWrite(val deadline: TimeMark, val credit: NativeWriteLedger.Credit) {

    val ticket = Ticket()

    internal class Ticket : TrackedWriteTicket {

        @Volatile
        override var state = TrackedWriteState.PENDING
            private set

        // Owner lock serializes terminal transitions; readers only poll the detached ticket.
        fun finish(next: TrackedWriteState) {
            check(next != TrackedWriteState.PENDING)
            if (state == TrackedWriteState.PENDING) state = next
        }
    }
}
