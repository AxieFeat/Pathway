package pathway.websocket

import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.TestTimeSource
import org.eclipse.jetty.websocket.api.StatusCode
import pathway.session.BorrowedBytes
import pathway.session.OfferResult
import pathway.session.SessionGroup
import pathway.session.WebSocketSession
import pathway.websocket.jetty.BinaryAssembler
import pathway.websocket.jetty.SocketHub

internal class BinarySnapshotBoundaryTest {

    @Test
    fun wholeHeapFrameBypassesIntermediateArrayButPortableAdmissionDetachesTheMessage() {
        fixture { _, assembler, core, group ->
            val native = PAYLOAD.copyOf()
            val frame = ByteBuffer.wrap(native)

            assertNull(assembler.add(frame, true, core))

            assertSame(native, core.handoff)
            assertEquals(frame.limit(), frame.position())
            assertEquals(PAYLOAD.size.toLong(), group.retainedBytes)
            native.fill(MUTATED)
            assertSnapshot(core, group, PAYLOAD)

            val empty = ByteArray(0)
            assertNull(assembler.add(ByteBuffer.wrap(empty), true, core))
            assertSame(empty, core.handoff)
            assertEquals(1, group.retainedMessages)
            assertSnapshot(core, group, empty)
        }
    }

    @Test
    fun directReadOnlyAndSlicedFramesNeverAdmitAdjacentOrWritableEngineStorageByAlias() {
        fixture { _, assembler, core, group ->
            val native = PAYLOAD.copyOf()
            val surrounded = byteArrayOf(GUARD) + PAYLOAD + byteArrayOf(GUARD)
            val withTail = PAYLOAD + byteArrayOf(GUARD)
            val frames = listOf(
                ByteBuffer.allocateDirect(PAYLOAD.size).put(PAYLOAD).flip() to null,
                ByteBuffer.wrap(native).asReadOnlyBuffer() to native,
                ByteBuffer.wrap(surrounded, 1, PAYLOAD.size) to surrounded,
                ByteBuffer.wrap(surrounded, 1, PAYLOAD.size).slice() to surrounded,
                ByteBuffer.wrap(withTail).limit(PAYLOAD.size) to withTail,
            )
            for ((frame, backing) in frames) {
                native.indices.forEach { native[it] = PAYLOAD[it] }
                PAYLOAD.copyInto(surrounded, destinationOffset = 1)
                PAYLOAD.copyInto(withTail)

                assertNull(assembler.add(frame, true, core))

                val handoff = assertNotNull(core.handoff)
                assertContentEquals(PAYLOAD, handoff)
                assertEquals(frame.limit(), frame.position())
                if (backing != null) {
                    assertNotSame(backing, handoff)
                    backing.fill(MUTATED)
                } else {
                    frame.put(0, MUTATED)
                }
                handoff.fill(MUTATED)
                assertSnapshot(core, group, PAYLOAD)
            }
        }
    }

    @Test
    fun fullSizeAndShortFragmentedMessagesReleaseScratchAndKeepOnlyAnIndependentOrderedSnapshot() {
        fixture { hub, assembler, core, group ->
            for (size in listOf(core.messageLimit, PAYLOAD.size)) {
                val expected = ByteArray(size) { index -> index.toByte() }
                val first = expected.copyOfRange(0, 1)
                val last = expected.copyOfRange(1, expected.size)
                val previous = core.handoff

                assertNull(assembler.add(ByteBuffer.wrap(first), false, core))
                assertSame(previous, core.handoff)
                assertEquals(core.messageLimit.toLong(), hub.usage.assemblyBytes)
                assertEquals(0, group.retainedMessages)
                first.fill(MUTATED)

                assertNull(assembler.add(ByteBuffer.wrap(last), true, core))

                assertEquals(0L, hub.usage.assemblyBytes)
                val handoff = assertNotNull(core.handoff)
                assertEquals(size, handoff.size)
                assertContentEquals(expected, handoff)
                assertEquals(size.toLong(), group.retainedBytes)
                last.fill(MUTATED)
                handoff.fill(MUTATED)
                assertSnapshot(core, group, expected)
            }
        }
    }

    @Test
    fun fullQueueRejectsTheWholeFrameBeforeTouchingItsBorrowedStorage() {
        fixture { _, assembler, core, group ->
            val first = PAYLOAD.copyOf()
            assertEquals(OfferResult.ACCEPTED, core.receiveBinary(first))
            val next = ByteBuffer.wrap(PAYLOAD.copyOf())

            assertEquals(StatusCode.TRY_AGAIN_LATER, assembler.add(next, true, core))

            assertEquals(0, next.position())
            assertSame(first, core.handoff)
            assertEquals(1, group.retainedMessages)
            assertSnapshot(core, group, PAYLOAD)
        }
    }

    private fun fixture(action: (SocketHub, BinaryAssembler, RecordingSession, SessionGroup) -> Unit) {
        val options = LoopbackFixtures.options
        val group = SessionGroup.create(1, options.maxBytes, options.maxMessages, TestTimeSource())
        val core = RecordingSession(assertNotNull(group.tryOpen(options.session)))
        SocketHub(options).use { hub ->
            synchronized(hub) {
                val assembler = BinaryAssembler(hub)
                try {
                    action(hub, assembler, core, group)
                } finally {
                    assembler.clear()
                    core.cancel()
                }
            }
        }
    }

    private fun assertSnapshot(core: RecordingSession, group: SessionGroup, expected: ByteArray) {
        var borrowed: BorrowedBytes? = null
        assertTrue(core.readNext { view ->
            borrowed = view
            assertContentEquals(expected, view.copy())
        })
        assertFailsWith<IllegalStateException> { assertNotNull(borrowed).copy() }
        assertEquals(0, group.retainedMessages)
        assertEquals(0L, group.retainedBytes)
    }

    private class RecordingSession(private val core: WebSocketSession) : WebSocketSession by core {

        var handoff: ByteArray? = null
            private set

        override fun receiveBinary(payload: ByteArray): OfferResult {
            handoff = payload
            return core.receiveBinary(payload)
        }
    }

    private companion object {

        private const val GUARD: Byte = 0x7f
        private const val MUTATED: Byte = 0x33
        private val PAYLOAD = byteArrayOf(1, -2, 0, 3)
    }
}
