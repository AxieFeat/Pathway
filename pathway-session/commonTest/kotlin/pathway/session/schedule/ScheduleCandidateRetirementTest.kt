package pathway.session.schedule

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.TestTimeSource

internal class ScheduleCandidateRetirementTest {

    @Test
    fun closureDuringLaterMembershipDoesNotAccrueRetiredCredit() {
        val group = OutboundScheduler<String>(timeSource = TestTimeSource())
        val first = open(group, "first")
        val second = open(group, "second")
        val seen = mutableListOf<Long>()
        val ready = observed(setOf(first, second), seen) { peer ->
            if (peer === second) group.close()
        }
        assertNull(group.claimNext(ready))
        assertEquals(listOf(first.id, second.id), seen)
        assertEquals(ScheduleStop.CANCELLED, first.stopReason)
        assertEquals(ScheduleStop.CANCELLED, second.stopReason)
        assertEquals(0, group.usage.retainedEntries)
        assertEquals(0L, group.usage.retainedBytes)
        assertNull(group.tryOpen())
    }

    @Test
    fun partialRetirementPreservesRotationAndDoesNotAdmitLaterPeersToTheSnapshot() {
        val group = OutboundScheduler<String>(OutboundScheduleLimits(maxPeers = 3, quantumBytes = 1), TestTimeSource())
        val first = open(group, "first")
        val second = open(group, "second")
        val third = open(group, "third")
        val seen = mutableListOf<Long>()
        var later: OutboundPeer<String>? = null
        val ready = observed(setOf(first, second, third), seen) { peer ->
            if (peer === third) {
                first.cancel()
                later = open(group, "later")
            }
        }
        val next = assertNotNull(group.claimNext(ready))
        assertEquals(second, next.peer)
        assertEquals(listOf(first.id, second.id, third.id), seen)
        complete(next)
        val newPeer = assertNotNull(later)
        for (expected in listOf(third, newPeer)) {
            val selected = assertNotNull(group.claimNext(setOf(newPeer, third)))
            assertEquals(expected, selected.peer)
            complete(selected)
        }
        assertEquals(0, group.usage.retainedEntries)
        assertEquals(0L, group.usage.retainedBytes)
    }

    @Test
    fun earlierPeerSelectedDuringMembershipDoesNotBlockAnotherReadyWriter() {
        val group = OutboundScheduler<String>(timeSource = TestTimeSource())
        val first = open(group, "first")
        val second = open(group, "second")
        assertEquals(ScheduleOffer.ACCEPTED, first.offer(TrafficClass.CONTROL, "pending", 1))
        val seen = mutableListOf<Long>()
        var held: Selection<String>? = null
        val ready = observed(setOf(first, second), seen) { peer ->
            if (peer === second) held = group.claimNext(setOf(first))
        }
        val selection = assertNotNull(group.claimNext(ready))
        val earlier = assertNotNull(held)
        assertEquals("first", earlier.value)
        assertEquals("second", selection.value)
        assertEquals(listOf(first.id, second.id), seen)
        assertEquals(1, group.usage.pendingEntries)
        assertEquals(2, group.usage.heldEntries)
        assertNull(group.claimNext(setOf(first, second)))
        complete(selection)
        assertTrue(earlier.defer())
        assertFalse(earlier.complete())
        for (expected in listOf("first", "pending")) {
            val next = assertNotNull(group.claimNext(setOf(first)))
            assertEquals(expected, next.value)
            complete(next)
        }
        assertEquals(0, group.usage.retainedEntries)
        assertEquals(0L, group.usage.retainedBytes)
    }

    private fun observed(
        members: Set<OutboundPeer<String>>, seen: MutableList<Long>, onContains: (OutboundPeer<String>) -> Unit,
    ): Set<OutboundPeer<String>> = object : Set<OutboundPeer<String>> by members {

        override fun contains(element: OutboundPeer<String>): Boolean {
            seen.add(element.id)
            onContains(element)

            return element in members
        }
    }

    private fun open(group: OutboundScheduler<String>, value: String): OutboundPeer<String> {
        val peer = assertNotNull(group.tryOpen())
        assertEquals(ScheduleOffer.ACCEPTED, peer.offer(TrafficClass.CONTROL, value, 1))

        return peer
    }

    private fun complete(selection: Selection<String>) {
        assertTrue(selection.handedOff(1))
        assertTrue(selection.complete())
    }
}
