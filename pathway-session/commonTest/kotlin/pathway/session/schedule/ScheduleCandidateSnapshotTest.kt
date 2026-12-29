package pathway.session.schedule

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.TestTimeSource

internal class ScheduleCandidateSnapshotTest {

    @Test
    fun sparseReadyPeersWrapAfterRemovingTheNextRegisteredPeer() {
        val group = OutboundScheduler<String>(OutboundScheduleLimits(maxPeers = 4, quantumBytes = 1), TestTimeSource())
        val first = open(group, "first")
        val second = open(group, "second")
        val third = open(group, "third")
        val fourth = open(group, "fourth")
        val chosenThird = assertNotNull(group.claimNext(setOf(third)))
        assertEquals(third, chosenThird.peer)
        complete(chosenThird)

        fourth.cancel()
        val newer = open(group, "newer")
        val ready = linkedSetOf(second, first, fourth, newer, third)
        for (expected in listOf(newer, first, second)) {
            val selection = assertNotNull(group.claimNext(ready))
            assertEquals(expected, selection.peer)
            complete(selection)
        }
        assertEquals(0, group.usage.retainedEntries)
        assertEquals(0L, group.usage.retainedBytes)
    }

    @Test
    fun membershipVisitsTheSameRotatedSnapshotWhenAVisitedPeerRetires() {
        val group = OutboundScheduler<String>(OutboundScheduleLimits(maxPeers = 3), TestTimeSource())
        val first = open(group, "first")
        val second = open(group, "second")
        val third = open(group, "third")
        complete(assertNotNull(group.claimNext(setOf(first))))
        assertEquals(ScheduleOffer.ACCEPTED, first.offer(TrafficClass.CONTROL, "again", 1))

        val visited = mutableListOf<Long>()
        var newer: OutboundPeer<String>? = null
        val ready = object : Set<OutboundPeer<String>> by setOf(first, second, third) {
            override fun contains(element: OutboundPeer<String>): Boolean {
                visited.add(element.id)
                if (element === second) {
                    second.cancel()
                    newer = open(group, "newer")
                }
                return true
            }
        }
        val selection = assertNotNull(group.claimNext(ready))
        assertEquals(third, selection.peer)
        assertEquals(listOf(second.id, third.id, first.id), visited)
        complete(selection)
        val admittedLater = assertNotNull(newer)
        val subsequent = assertNotNull(group.claimNext(setOf(first, admittedLater)))
        assertEquals(admittedLater, subsequent.peer)
        complete(subsequent)
        assertEquals(1, group.usage.retainedEntries)
        assertEquals(1L, group.usage.retainedBytes)
    }

    @Test
    fun maximumRegistrationRetainsOnlySparseEligiblePeersInStableRotation() {
        val group = OutboundScheduler<String>(OutboundScheduleLimits(maxPeers = 1_024, groupBytes = 33_554_432L,
                groupEntries = 8_192, quantumBytes = 1), TestTimeSource())
        val peers = List(1_024) { open(group, "$it") }
        val ready = linkedSetOf(peers.last(), peers[511], peers.first())
        complete(assertNotNull(group.claimNext(setOf(peers[511]))))
        for (expected in listOf(peers.last(), peers.first())) {
            val selection = assertNotNull(group.claimNext(ready))
            assertEquals(expected, selection.peer)
            complete(selection)
        }
        assertEquals(1_021, group.usage.pendingEntries)
        assertEquals(1_021L, group.usage.pendingBytes)
        assertEquals(0, group.usage.heldEntries)
        group.close()
        assertEquals(0, group.usage.retainedEntries)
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
