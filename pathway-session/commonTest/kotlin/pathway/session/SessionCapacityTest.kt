package pathway.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.TestTimeSource

internal class SessionCapacityTest {

    @Test
    fun admissionAndCombinedBudgetsAreSharedAcrossPeers() {
        val group = SessionGroup.create(PEERS, GROUP_BYTES, GROUP_MESSAGES, TestTimeSource())
        val first = assertNotNull(group.tryOpen(LIMITS))
        val second = assertNotNull(group.tryOpen(LIMITS))
        assertNull(group.tryOpen(LIMITS))

        assertEquals(OfferResult.ACCEPTED, first.send(FULL))
        val write = assertNotNull(first.nextWrite())
        assertEquals(OfferResult.ACCEPTED, second.receiveBinary(FULL))
        assertEquals(OfferResult.WOULD_BLOCK, first.send(ONE))
        assertEquals(OfferResult.WOULD_BLOCK, second.receiveBinary(ONE))
        assertEquals(GROUP_BYTES, group.retainedBytes)

        write.complete()
        assertEquals(OfferResult.ACCEPTED, second.send(FULL))
        first.cancel()
        assertNotNull(group.tryOpen(LIMITS))
        second.cancel()
        assertEquals(0L, group.retainedBytes)
        assertEquals(0, group.retainedMessages)
    }

    @Test
    fun emptyMessagesCannotBypassPeerOrGroupCountLimits() {
        val group = SessionGroup.create(PEERS, GROUP_BYTES, GROUP_MESSAGES, TestTimeSource())
        val first = assertNotNull(group.tryOpen(LIMITS))
        val second = assertNotNull(group.tryOpen(LIMITS))

        repeat(PEER_MESSAGES) {
            assertEquals(OfferResult.ACCEPTED, first.send(EMPTY))
        }
        assertEquals(OfferResult.WOULD_BLOCK, first.send(EMPTY))
        assertEquals(OfferResult.ACCEPTED, second.receiveBinary(EMPTY))
        assertEquals(OfferResult.WOULD_BLOCK, second.receiveBinary(EMPTY))
        assertEquals(0L, group.retainedBytes)
        assertEquals(GROUP_MESSAGES, group.retainedMessages)

        first.cancel()
        second.cancel()
        assertEquals(0, group.retainedMessages)
    }

    @Test
    fun outstandingWritesRemainInsideThePeerByteLimit() {
        val group = SessionGroup.create(PEERS, GROUP_BYTES, GROUP_MESSAGES, TestTimeSource())
        val session = assertNotNull(group.tryOpen(LIMITS))
        assertEquals(OfferResult.ACCEPTED, session.send(FULL))
        val write = assertNotNull(session.nextWrite())

        assertEquals(OfferResult.WOULD_BLOCK, session.send(ONE))
        assertEquals(FULL.size, session.outbound.bytes)
        assertEquals(1, session.outbound.messages)
        assertNull(session.nextWrite())

        write.complete()
        assertEquals(OfferResult.ACCEPTED, session.send(ONE))
        session.cancel()
    }

    @Test
    fun oversizeLocalArgumentDoesNotPoisonButRemoteViolationCloses() {
        val group = SessionGroup.create(PEERS, GROUP_BYTES, GROUP_MESSAGES, TestTimeSource())
        val session = assertNotNull(group.tryOpen(LIMITS))
        val oversized = ByteArray(FULL.size + 1)

        assertFailsWith<IllegalArgumentException> { session.send(oversized) }
        assertEquals(0, group.retainedMessages)
        assertEquals(OfferResult.ACCEPTED, session.receiveBinary(FULL))
        assertEquals(OfferResult.WOULD_BLOCK, session.receiveBinary(ONE))
        assertEquals(OfferResult.CLOSED, session.receiveBinary(oversized))
        assertEquals(CloseReason.MESSAGE_TOO_LARGE, session.closeReason)
        assertEquals(0, group.openSessions)
        assertEquals(0L, group.retainedBytes)
        assertEquals(OfferResult.CLOSED, session.send(oversized))
    }

    @Test
    fun invalidCapacitiesAreRejectedBeforeOpening() {
        assertFailsWith<IllegalArgumentException> { SessionGroup.create(0, GROUP_BYTES, GROUP_MESSAGES) }
        assertFailsWith<IllegalArgumentException> { SessionGroup.create(PEERS, 0L, GROUP_MESSAGES) }
        assertFailsWith<IllegalArgumentException> { SessionGroup.create(PEERS, GROUP_BYTES, 0) }

        val group = SessionGroup.create(PEERS, GROUP_BYTES, GROUP_MESSAGES)
        assertFailsWith<IllegalArgumentException> { group.tryOpen() }
        assertEquals(0, group.openSessions)
    }

    private companion object {

        private const val PEERS = 2
        private const val MESSAGE_BYTES = 4
        private const val GROUP_BYTES = 8L
        private const val GROUP_MESSAGES = 3
        private const val PEER_MESSAGES = 2
        private val EMPTY = byteArrayOf()
        private val ONE = ByteArray(1)
        private val FULL = ByteArray(MESSAGE_BYTES)
        private val LIMITS = SessionLimits(MESSAGE_BYTES, MESSAGE_BYTES, MESSAGE_BYTES, PEER_MESSAGES)
    }
}
