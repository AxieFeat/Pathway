package pathway.session.schedule

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.TestTimeSource

internal class ScheduleFairnessTest {

    @Test
    fun allQueuedFramesLargerThanInitialCreditStillProduceOneSelection() {
        val limits = OutboundScheduleLimits(maxMessageBytes = 64, quantumBytes = 1)
        val group = OutboundScheduler<String>(limits, TestTimeSource())
        val peer = assertNotNull(group.tryOpen())
        assertEquals(ScheduleOffer.ACCEPTED, peer.offer(TrafficClass.BULK, "large", 64))
        val selected = assertNotNull(group.claimNext(setOf(peer)))
        assertEquals("large", selected.value)
        assertEquals(64L, group.usage.heldBytes)
        assertTrue(selected.handedOff(64))
        assertTrue(selected.complete())
        assertEquals(0L, group.usage.retainedBytes)
    }

    @Test
    fun readySetOrderCannotChangePeerRotationAndHeldWriterCannotBlockOtherPeer() {
        val group = OutboundScheduler<String>(OutboundScheduleLimits(quantumBytes = 1), TestTimeSource())
        val first = assertNotNull(group.tryOpen())
        val second = assertNotNull(group.tryOpen())
        assertEquals(ScheduleOffer.ACCEPTED, first.offer(TrafficClass.CONTROL, "first", 1))
        assertEquals(ScheduleOffer.ACCEPTED, second.offer(TrafficClass.CONTROL, "second", 1))
        val reversed = linkedSetOf(second, first)
        val stalled = assertNotNull(group.claimNext(reversed))
        assertEquals(first.id, stalled.peer.id)
        assertTrue(stalled.handedOff(1))
        assertEquals(ScheduleOffer.ACCEPTED, first.offer(TrafficClass.CONTROL, "behind", 1))
        val independent = assertNotNull(group.claimNext(reversed))
        assertEquals(second.id, independent.peer.id)
        assertTrue(independent.handedOff(1))
        assertTrue(independent.complete())
        assertNull(group.claimNext(reversed))
        assertTrue(stalled.complete())
        assertEquals("behind", assertNotNull(group.claimNext(reversed)).value)
    }

    @Test
    fun weightedEntryTurnsGiveBulkServiceUnderContinuedControlLoad() {
        val group = OutboundScheduler<String>(OutboundScheduleLimits(quantumBytes = 4, controlEntriesPerPeer = 16), TestTimeSource())
        val peer = assertNotNull(group.tryOpen())
        repeat(8) { assertEquals(ScheduleOffer.ACCEPTED, peer.offer(TrafficClass.CONTROL, "control", 1)) }
        repeat(4) { assertEquals(ScheduleOffer.ACCEPTED, peer.offer(TrafficClass.RELIABLE, "reliable", 1)) }
        repeat(2) { assertEquals(ScheduleOffer.ACCEPTED, peer.offer(TrafficClass.REPLACEABLE, "state", 1)) }
        repeat(2) { assertEquals(ScheduleOffer.ACCEPTED, peer.offer(TrafficClass.BULK, "bulk", 1)) }
        val observed = List(16) {
            val selected = assertNotNull(group.claimNext(setOf(peer)))
            val traffic = selected.traffic
            assertTrue(selected.handedOff(1))
            assertTrue(selected.complete())
            traffic
        }
        val round = listOf(TrafficClass.CONTROL, TrafficClass.CONTROL, TrafficClass.CONTROL, TrafficClass.CONTROL,
                TrafficClass.RELIABLE, TrafficClass.RELIABLE, TrafficClass.REPLACEABLE, TrafficClass.BULK)
        assertEquals(round + round, observed)
        assertEquals(0, peer.usage.retainedEntries)
    }

    @Test
    fun continuousOneByteControlCannotStarveMaximumBulkAtOneByteQuantum() {
        val group = OutboundScheduler<String>(OutboundScheduleLimits(maxMessageBytes = 64, quantumBytes = 1), TestTimeSource())
        val peer = assertNotNull(group.tryOpen())
        assertEquals(ScheduleOffer.ACCEPTED, peer.offer(TrafficClass.BULK, "bulk", 64))
        repeat(64) {
            assertEquals(ScheduleOffer.ACCEPTED, peer.offer(TrafficClass.CONTROL, "control", 1))
            val control = assertNotNull(group.claimNext(setOf(peer)))
            assertEquals(TrafficClass.CONTROL, control.traffic)
            assertTrue(control.handedOff(1))
            assertTrue(control.complete())
        }
        assertEquals(ScheduleOffer.ACCEPTED, peer.offer(TrafficClass.CONTROL, "control", 1))
        val bulk = assertNotNull(group.claimNext(setOf(peer)))
        assertEquals(TrafficClass.BULK, bulk.traffic)
        assertTrue(bulk.handedOff(64))
        assertTrue(bulk.complete())
        assertEquals(TrafficClass.CONTROL, assertNotNull(group.claimNext(setOf(peer))).traffic)
    }

    @Test
    fun anotherReadyPeerContinuesWhileLargeSelectedClassAccumulatesSharedCredit() {
        val group = OutboundScheduler<String>(OutboundScheduleLimits(maxMessageBytes = 64, quantumBytes = 1), TestTimeSource())
        val first = assertNotNull(group.tryOpen())
        val second = assertNotNull(group.tryOpen())
        first.offer(TrafficClass.BULK, "bulk", 64)
        var bulkServed = false
        var independent = 0
        repeat(128) {
            if (bulkServed) return@repeat
            for (peer in listOf(first, second)) {
                if (peer.usage.controlEntries == 0) assertEquals(ScheduleOffer.ACCEPTED, peer.offer(TrafficClass.CONTROL, "control", 1))
            }

            val selection = assertNotNull(group.claimNext(linkedSetOf(second, first)))
            if (selection.traffic == TrafficClass.BULK) {
                assertEquals(first.id, selection.peer.id)
                bulkServed = true
            } else if (selection.peer === second) {
                independent++
            }

            assertTrue(selection.handedOff(selection.reservedBytes))
            assertTrue(selection.complete())
        }
        assertTrue(bulkServed)
        assertTrue(independent >= 32)
    }

    @Test
    fun conservativeReservationSurvivesUntilActualOwnerCompletionAndDeferRestoresHead() {
        val group = OutboundScheduler<String>(timeSource = TestTimeSource())
        val peer = assertNotNull(group.tryOpen())
        assertEquals(ScheduleOffer.ACCEPTED, peer.offer(TrafficClass.RELIABLE, "first", 8))
        assertEquals(ScheduleOffer.ACCEPTED, peer.offer(TrafficClass.RELIABLE, "second", 4))
        val before = assertNotNull(group.claimNext(setOf(peer)))
        assertFalse(before.complete())
        assertTrue(before.defer())
        val selected = assertNotNull(group.claimNext(setOf(peer)))
        assertEquals("first", selected.value)
        assertFalse(selected.handedOff(9))
        assertTrue(selected.handedOff(1))
        assertFalse(selected.defer())
        assertEquals(8L, peer.usage.heldBytes)
        assertEquals(12L, peer.usage.retainedBytes)
        assertTrue(selected.complete())
        assertFalse(selected.complete())
        assertEquals(4L, peer.usage.retainedBytes)
        assertEquals("second", assertNotNull(group.claimNext(setOf(peer))).value)
    }
}
