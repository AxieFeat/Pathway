package pathway.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

internal class SessionDeadlineTest {

    private val clock = TestTimeSource()
    private val group = SessionGroup.create(1, GROUP_BYTES, MAX_MESSAGES, clock)
    private val session = assertNotNull(group.tryOpen(LIMITS))

    @Test
    fun aStalledWriterExpiresAtTheExactBoundaryEvenWithoutNewTraffic() {
        assertEquals(OfferResult.ACCEPTED, session.send(BYTES))
        val write = assertNotNull(session.nextWrite())
        clock += MAX_AGE - STEP
        session.tick()
        assertEquals(SessionState.OPEN, session.state)

        clock += STEP
        session.tick()
        assertEquals(SessionState.CLOSED, session.state)
        assertEquals(CloseReason.BACKLOG_EXPIRED, session.closeReason)
        assertFailsWith<IllegalStateException> { write.bytes.copy() }
        write.complete()
        assertEquals(0, group.retainedMessages)
    }

    @Test
    fun unreadInputExpiresWithoutBeingDelivered() {
        assertEquals(OfferResult.ACCEPTED, session.receiveBinary(BYTES))
        clock += MAX_AGE

        assertFalse(session.readNext { error(UNEXPECTED_READ) })
        assertEquals(CloseReason.BACKLOG_EXPIRED, session.closeReason)
        assertEquals(0L, group.retainedBytes)
    }

    @Test
    fun timeSpentInCallbackIsIncludedInRetention() {
        assertEquals(OfferResult.ACCEPTED, session.receiveBinary(BYTES))
        assertTrue(session.readNext { clock += MAX_AGE })

        assertEquals(CloseReason.BACKLOG_EXPIRED, session.closeReason)
        assertEquals(0, group.retainedMessages)
    }

    @Test
    fun gracefulCloseDrainsOldWritesButRejectsNewOnes() {
        assertEquals(OfferResult.ACCEPTED, session.send(BYTES))
        session.requestClose()
        assertEquals(SessionState.CLOSING, session.state)
        assertFalse(session.isReadyToClose)
        assertEquals(OfferResult.CLOSED, session.send(BYTES))
        assertEquals(OfferResult.CLOSED, session.receiveBinary(BYTES))

        val write = assertNotNull(session.nextWrite())
        assertFalse(session.isReadyToClose)
        write.complete()
        assertTrue(session.isReadyToClose)
        session.peerClosed()

        assertEquals(CloseReason.GRACEFUL, session.closeReason)
        assertEquals(0, group.openSessions)
        assertNull(session.nextWrite())
    }

    @Test
    fun repeatedCloseDoesNotExtendTheDeadline() {
        assertEquals(OfferResult.ACCEPTED, session.send(BYTES))
        val write = assertNotNull(session.nextWrite())
        session.requestClose()
        clock += GRACE - STEP
        session.requestClose()
        assertEquals(SessionState.CLOSING, session.state)

        clock += STEP
        write.complete()
        assertEquals(CloseReason.CLOSE_TIMEOUT, session.closeReason)
        assertEquals(0L, group.retainedBytes)
        assertFailsWith<IllegalStateException> { write.bytes.size }
    }

    @Test
    fun peerCloseWithUndrainedDataIsNotReportedAsGraceful() {
        assertEquals(OfferResult.ACCEPTED, session.send(BYTES))
        session.requestClose()
        session.peerClosed()

        assertEquals(CloseReason.PEER_CLOSED, session.closeReason)
        assertEquals(0, group.retainedMessages)
        assertFalse(session.isReadyToClose)
    }

    @Test
    fun laterNotificationsCannotOverwriteTextMessageRejection() {
        assertEquals(OfferResult.ACCEPTED, session.receiveBinary(BYTES))
        session.receiveText()
        session.cancel()

        assertEquals(CloseReason.TEXT_MESSAGE, session.closeReason)
        assertEquals(0, group.retainedMessages)
        assertEquals(OfferResult.CLOSED, session.send(BYTES))
    }

    private companion object {

        private const val GROUP_BYTES = 131_072L
        private const val MAX_MESSAGES = 8
        private const val UNEXPECTED_READ = "Expired payload reached the consumer."
        private val MAX_AGE = 20.milliseconds
        private val GRACE = 10.milliseconds
        private val STEP = 1.milliseconds
        private val LIMITS = SessionLimits(maxAge = MAX_AGE, closeGrace = GRACE)
        private val BYTES = byteArrayOf(1)
    }
}
