package pathway.websocket

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import pathway.websocket.jetty.NativeWriteLedger

internal class NativeWriteLedgerTest {

    @Test
    fun acceptanceReservesBytesAndEmptyWriteSlotsBeforeADetach() {
        val ledger = NativeWriteLedger(TrackedWriteLimits(8L, 2))
        val data = assertNotNull(ledger.reserve(8))
        assertNull(ledger.reserve(1))
        val empty = assertNotNull(ledger.reserve(0))
        assertNull(ledger.reserve(0))
        assertEquals(TrackedWriterUsage(8L, 2, 0L, 0), ledger.usage)

        ledger.detach(data)
        ledger.detach(empty)
        assertEquals(TrackedWriterUsage(8L, 2, 8L, 2), ledger.usage)

        ledger.release(data)
        assertEquals(TrackedWriterUsage(0L, 1, 0L, 1), ledger.usage)
        ledger.release(empty)
        assertEquals(EMPTY, ledger.usage)
    }

    @Test
    fun anOldCreditNeverRefundsANewerReservation() {
        val ledger = NativeWriteLedger(TrackedWriteLimits(8L, 1))
        val old = assertNotNull(ledger.reserve(8))
        ledger.detach(old)
        ledger.release(old)
        val current = assertNotNull(ledger.reserve(8))
        ledger.detach(current)

        ledger.release(old)
        assertEquals(TrackedWriterUsage(8L, 1, 8L, 1), ledger.usage)
        assertNull(ledger.reserve(0))
        ledger.release(current)
        assertEquals(EMPTY, ledger.usage)
    }

    @Test
    fun endpointStopRetiresUndeliveredCreditsAndLateCallbacksAreHarmless() {
        val ledger = NativeWriteLedger(TrackedWriteLimits(8L, 2))
        val first = assertNotNull(ledger.reserve(4))
        val second = assertNotNull(ledger.reserve(4))
        ledger.detach(first)
        ledger.stopped()

        ledger.release(first)
        ledger.release(second)
        assertEquals(EMPTY, ledger.usage)
    }

    private companion object {

        private val EMPTY = TrackedWriterUsage(0L, 0, 0L, 0)
    }
}
