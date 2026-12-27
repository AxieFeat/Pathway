package pathway.websocket.jetty

import kotlin.time.TimeMark
import pathway.websocket.TrackedWriteState
import pathway.websocket.TrackedWriteTicket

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
