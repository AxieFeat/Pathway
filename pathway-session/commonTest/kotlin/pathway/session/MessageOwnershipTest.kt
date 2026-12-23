package pathway.session

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.TestTimeSource

internal class MessageOwnershipTest {

    private val group = SessionGroup.create(1, GROUP_BYTES, GROUP_MESSAGES, TestTimeSource())
    private val session = assertNotNull(group.tryOpen())

    @Test
    fun writerGetsAnImmutableSnapshotAndLateCompletionDoesNotTouchTheNextWrite() {
        val input = byteArrayOf(FIRST)
        assertEquals(OfferResult.ACCEPTED, session.send(input))
        input.fill(SECOND)
        assertEquals(OfferResult.ACCEPTED, session.send(input))

        val first = assertNotNull(session.nextWrite())
        assertEquals(FIRST, first.bytes[0])
        first.bytes.copy().fill(SECOND)
        assertEquals(FIRST, first.bytes[0])
        assertNull(session.nextWrite())
        first.complete()
        assertFailsWith<IllegalStateException> { first.bytes.copy() }

        val second = assertNotNull(session.nextWrite())
        first.fail()
        first.complete()
        assertEquals(SessionState.OPEN, session.state)
        assertEquals(1, group.retainedMessages)
        assertEquals(SECOND, second.bytes[0])
        second.complete()
        assertEquals(0L, group.retainedBytes)
    }

    @Test
    fun copyIntoReusesStorageAndRejectsAnInvalidRangeBeforeAnyWrite() {
        assertEquals(OfferResult.ACCEPTED, session.receiveBinary(byteArrayOf(FIRST, SECOND)))
        val destination = byteArrayOf(0, 0, 0, 0)
        var stale: BorrowedBytes? = null

        assertTrue(session.readNext { message ->
            stale = message
            assertFailsWith<IllegalArgumentException> { message.copyInto(destination, -1) }
            assertFailsWith<IllegalArgumentException> { message.copyInto(destination, Int.MAX_VALUE) }
            assertFailsWith<IllegalArgumentException> { message.copyInto(destination, destination.lastIndex) }
            assertContentEquals(byteArrayOf(0, 0, 0, 0), destination)

            message.copyInto(destination, destination.size - message.size)
            assertContentEquals(byteArrayOf(0, 0, FIRST, SECOND), destination)
        })

        assertFailsWith<IllegalStateException> { assertNotNull(stale).copyInto(destination) }
    }

    @Test
    fun readerMustCopyToRetainAndCannotNestAnotherBorrow() {
        val input = byteArrayOf(FIRST)
        assertEquals(OfferResult.ACCEPTED, session.receiveBinary(input))
        input.fill(SECOND)
        assertEquals(OfferResult.ACCEPTED, session.receiveBinary(input))

        var borrowed: BorrowedBytes? = null
        var owned: ByteArray? = null
        assertTrue(session.readNext { message ->
            borrowed = message
            owned = message.copy()
            assertFalse(session.readNext { error(UNEXPECTED_READ) })
            assertEquals(2, session.inbound.messages)
            assertFailsWith<IndexOutOfBoundsException> { message[message.size] }
        })

        val stale = assertNotNull(borrowed)
        assertFailsWith<IllegalStateException> { stale.size }
        assertFailsWith<IllegalStateException> { stale[0] }
        assertContentEquals(byteArrayOf(FIRST), owned)
        assertTrue(session.readNext { message -> assertEquals(SECOND, message[0]) })
        assertFalse(session.readNext { error(UNEXPECTED_READ) })
    }

    @Test
    fun callbackFailureReleasesTheBorrowWithoutDroppingTheNextMessage() {
        assertEquals(OfferResult.ACCEPTED, session.receiveBinary(byteArrayOf(FIRST)))
        assertEquals(OfferResult.ACCEPTED, session.receiveBinary(byteArrayOf(SECOND)))
        var stale: BorrowedBytes? = null

        assertFailsWith<IllegalArgumentException> {
            session.readNext { message ->
                stale = message
                throw IllegalArgumentException(CONSUMER_FAILURE)
            }
        }

        assertFailsWith<IllegalStateException> { assertNotNull(stale).copy() }
        assertEquals(1, group.retainedMessages)
        assertTrue(session.readNext { message -> assertEquals(SECOND, message[0]) })
        assertEquals(0, group.retainedMessages)
    }

    @Test
    fun cancellationDuringReadInvalidatesBothDirectionsAndReleasesExactlyOnce() {
        repeat(PENDING) {
            assertEquals(OfferResult.ACCEPTED, session.send(byteArrayOf(FIRST)))
            assertEquals(OfferResult.ACCEPTED, session.receiveBinary(byteArrayOf(SECOND)))
        }
        val write = assertNotNull(session.nextWrite())

        assertTrue(session.readNext { message ->
            session.cancel()
            assertFailsWith<IllegalStateException> { message.copy() }
            assertFailsWith<IllegalStateException> { write.bytes.copy() }
        })
        val replacement = assertNotNull(group.tryOpen())
        assertEquals(OfferResult.ACCEPTED, replacement.send(byteArrayOf(SECOND)))

        write.complete()
        write.fail()
        session.cancel()
        assertEquals(1, group.openSessions)
        assertEquals(1, group.retainedMessages)
        assertEquals(CloseReason.CANCELLED, session.closeReason)
        replacement.cancel()
        assertEquals(0L, group.retainedBytes)
    }

    @Test
    fun writeFailureRevokesOtherMessagesAndPreservesTheFirstReason() {
        assertEquals(OfferResult.ACCEPTED, session.send(byteArrayOf(FIRST)))
        assertEquals(OfferResult.ACCEPTED, session.receiveBinary(byteArrayOf(SECOND)))
        val write = assertNotNull(session.nextWrite())

        write.fail()
        session.peerClosed()
        session.receiveText()
        write.complete()

        assertEquals(CloseReason.WRITE_FAILED, session.closeReason)
        assertEquals(0, group.retainedMessages)
        assertFailsWith<IllegalStateException> { write.bytes.copy() }
        assertNull(session.nextWrite())
    }

    private companion object {

        private const val GROUP_BYTES = 131_072L
        private const val GROUP_MESSAGES = 8
        private const val PENDING = 2
        private const val FIRST: Byte = 0x11
        private const val SECOND: Byte = 0x22
        private const val UNEXPECTED_READ = "Unexpected nested or empty read."
        private const val CONSUMER_FAILURE = "Fixture consumer stopped."
    }
}
