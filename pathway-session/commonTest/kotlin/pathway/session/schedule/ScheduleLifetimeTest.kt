package pathway.session.schedule

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

internal class ScheduleLifetimeTest {

    @Test
    fun originalControlDeadlineIsExactThroughClaimAndHandoff() {
        val clock = TestTimeSource()
        val group = OutboundScheduler<String>(timeSource = clock)
        val peer = assertNotNull(group.tryOpen())
        assertEquals(ScheduleOffer.ACCEPTED, peer.offer(TrafficClass.CONTROL, "control", 8))
        clock += 175.milliseconds
        val selected = assertNotNull(group.claimNext(setOf(peer)))
        assertTrue(selected.handedOff(2))
        clock += 24.milliseconds
        group.tick()
        assertNull(peer.stopReason)
        assertEquals(8L, group.usage.heldBytes)
        clock += 1.milliseconds
        group.tick()
        assertEquals(ScheduleStop.CONTROL_EXPIRED, peer.stopReason)
        assertEquals(0L, group.usage.retainedBytes)
        assertFalse(selected.complete())
        assertFailsWith<IllegalStateException> { selected.value }
    }

    @Test
    fun pendingControlExpiryRefusesThePeerEvenIfWriterNeverBecameReady() {
        val clock = TestTimeSource()
        val group = OutboundScheduler<String>(timeSource = clock)
        val peer = assertNotNull(group.tryOpen())
        peer.offer(TrafficClass.CONTROL, "control", 1)
        assertNull(group.claimNext(emptySet()))
        clock += 200.milliseconds
        group.tick()
        assertEquals(ScheduleStop.CONTROL_EXPIRED, peer.stopReason)
        assertEquals(ScheduleOffer.CLOSED, peer.offer(TrafficClass.CONTROL, "late", 1))
    }

    @Test
    fun onlyPendingReplaceableExpiryDropsWithoutTerminatingAndBulkRemainsReliable() {
        val clock = TestTimeSource()
        val limits = OutboundScheduleLimits(replaceableAge = 10.milliseconds, bulkAge = 30.milliseconds)
        val group = OutboundScheduler<String>(limits, clock)
        val peer = assertNotNull(group.tryOpen())
        peer.offer(TrafficClass.REPLACEABLE, "obsolete", 1, 1)
        peer.offer(TrafficClass.BULK, "bulk", 2)
        clock += 10.milliseconds
        group.tick()
        assertNull(peer.stopReason)
        assertEquals(1L, group.usage.expiredReplaceable)
        assertEquals(2L, group.usage.retainedBytes)
        clock += 20.milliseconds
        group.tick()
        assertEquals(ScheduleStop.BULK_EXPIRED, peer.stopReason)
        assertEquals(0L, group.usage.retainedBytes)
    }

    @Test
    fun expiredClaimCannotBeDeferredIntoAnOtherwiseDroppableLane() {
        val clock = TestTimeSource()
        val group = OutboundScheduler<String>(timeSource = clock)
        val peer = assertNotNull(group.tryOpen())
        peer.offer(TrafficClass.REPLACEABLE, "claimed", 3)
        val selection = assertNotNull(group.claimNext(setOf(peer)))
        clock += 200.milliseconds
        assertFalse(selection.defer())
        assertEquals(ScheduleStop.ACTIVE_EXPIRED, peer.stopReason)
        assertEquals(0L, group.usage.expiredReplaceable)
    }

    @Test
    fun cancellationRefundsBothPeerAndGroupAndLateHandlesCannotRevive() {
        val group = OutboundScheduler<String>(OutboundScheduleLimits(maxPeers = 1), TestTimeSource())
        val peer = assertNotNull(group.tryOpen())
        peer.offer(TrafficClass.RELIABLE, "held", 7)
        val selected = assertNotNull(group.claimNext(setOf(peer)))
        assertTrue(selected.handedOff(3))
        peer.offer(TrafficClass.CONTROL, "pending", 1)
        peer.cancel()
        peer.cancel()
        assertFalse(selected.complete())
        assertFalse(selected.fail())
        assertEquals(ScheduleStop.CANCELLED, peer.stopReason)
        assertEquals(0L, group.usage.retainedBytes)
        assertNotNull(group.tryOpen())
        group.close()
        assertNull(group.tryOpen())
    }
}
