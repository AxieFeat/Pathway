package pathway.session.schedule

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.TestTimeSource

internal class ScheduleAdmissionTest {

    @Test
    fun fullBulkCannotConsumeReservedControlAndControlCannotConsumeBulkShare() {
        val group = OutboundScheduler<String>(limits(), TestTimeSource())
        val first = assertNotNull(group.tryOpen())
        val second = assertNotNull(group.tryOpen())
        assertEquals(ScheduleOffer.ACCEPTED, first.offer(TrafficClass.BULK, "a", 16))
        assertEquals(ScheduleOffer.ACCEPTED, first.offer(TrafficClass.BULK, "b", 16))
        assertEquals(ScheduleOffer.ACCEPTED, second.offer(TrafficClass.BULK, "c", 16))
        assertEquals(ScheduleOffer.WOULD_BLOCK, second.offer(TrafficClass.BULK, "d", 1))
        assertEquals(ScheduleOffer.ACCEPTED, first.offer(TrafficClass.CONTROL, "control", 16))
        assertEquals(ScheduleOffer.ACCEPTED, first.offer(TrafficClass.CONTROL, "empty", 0))
        assertEquals(ScheduleOffer.WOULD_BLOCK, first.offer(TrafficClass.CONTROL, "another", 0))
        assertEquals(ScheduleOffer.ACCEPTED, second.offer(TrafficClass.CONTROL, "control-2", 16))
        assertEquals(80L, group.usage.retainedBytes)
        assertEquals(6, group.usage.retainedEntries)
        assertEquals(32L, group.usage.controlBytes)
        group.close()
        assertEquals(0L, group.usage.retainedBytes)
        assertEquals(0, group.usage.retainedEntries)
    }

    @Test
    fun impossibleAndInvalidOffersHaveDefinitiveResults() {
        val group = OutboundScheduler<String>(limits().copy(controlBytesPerPeer = 8), TestTimeSource())
        val peer = assertNotNull(group.tryOpen())
        assertEquals(ScheduleOffer.INVALID, peer.offer(TrafficClass.RELIABLE, "negative", -1))
        assertEquals(ScheduleOffer.INVALID, peer.offer(TrafficClass.CONTROL, "wrong key", 1, 5))
        assertEquals(ScheduleOffer.TOO_LARGE, peer.offer(TrafficClass.CONTROL, "too big", 9))
        assertEquals(ScheduleOffer.TOO_LARGE, peer.offer(TrafficClass.BULK, "too big", 17))
        assertEquals(0, group.usage.retainedEntries)
    }

    @Test
    fun atomicReplacementRefusesWithoutLosingOldValueAndSuccessfulReplacementRefunds() {
        val settings = limits().copy(peerBytes = 24, controlBytesPerPeer = 8)
        val group = OutboundScheduler<String>(settings, TestTimeSource())
        val peer = assertNotNull(group.tryOpen())
        assertEquals(ScheduleOffer.ACCEPTED, peer.offer(TrafficClass.REPLACEABLE, "old", 4, 9))
        assertEquals(ScheduleOffer.ACCEPTED, peer.offer(TrafficClass.BULK, "bulk", 12))
        assertEquals(ScheduleOffer.WOULD_BLOCK, peer.offer(TrafficClass.REPLACEABLE, "too much", 8, 9))
        assertEquals(16L, peer.usage.retainedBytes)
        assertEquals(0L, peer.usage.superseded)
        assertEquals(ScheduleOffer.REPLACED, peer.offer(TrafficClass.REPLACEABLE, "latest", 2, 9))
        assertEquals(14L, peer.usage.retainedBytes)
        assertEquals(1L, peer.usage.superseded)
        val selection = assertNotNull(group.claimNext(setOf(peer)))
        assertEquals("latest", selection.value)
    }

    @Test
    fun claimedKeyIsNotReplacedUntilGenuinelyUnstampedDefer() {
        val group = OutboundScheduler<String>(limits(), TestTimeSource())
        val peer = assertNotNull(group.tryOpen())
        assertEquals(ScheduleOffer.ACCEPTED, peer.offer(TrafficClass.REPLACEABLE, "claimed", 8, 7))
        val old = assertNotNull(group.claimNext(setOf(peer)))
        assertEquals(ScheduleOffer.ACCEPTED, peer.offer(TrafficClass.REPLACEABLE, "new", 8, 7))
        assertEquals(ScheduleOffer.ACCEPTED, peer.offer(TrafficClass.CONTROL, "control", 2))
        assertEquals("claimed", old.value)
        assertEquals(18L, peer.usage.retainedBytes)
        assertEquals(0L, peer.usage.superseded)
        assertTrue(old.defer())
        assertFalse(old.defer())
        assertFailsWith<IllegalStateException> { old.value }
        assertEquals(10L, peer.usage.retainedBytes)
        assertEquals(1L, peer.usage.superseded)
        val next = assertNotNull(group.claimNext(setOf(peer)))
        assertTrue(next.value == "new" || next.value == "control")
    }

    private fun limits() = OutboundScheduleLimits(maxPeers = 2, groupBytes = 80, groupEntries = 8,
            peerBytes = 48, peerEntries = 4, controlBytesPerPeer = 16, controlEntriesPerPeer = 2,
            maxMessageBytes = 16, quantumBytes = 4)
}
