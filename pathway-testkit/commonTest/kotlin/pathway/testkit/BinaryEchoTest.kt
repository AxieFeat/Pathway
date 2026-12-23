package pathway.testkit

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotSame
import pathway.session.SessionLimits

internal class BinaryEchoTest {

    @Test
    fun knownOpaqueBytesReturnInOrderAndDetached() {
        val original = HEX_PATTERN.copyOf()
        val echoed = BinaryEcho.roundTrip(original)

        assertContentEquals(HEX_PATTERN, echoed)
        assertNotSame(original, echoed)
        echoed.fill(0)
        assertContentEquals(HEX_PATTERN, original)
    }

    @Test
    fun emptyMessageIsARealDelivery() {
        val original = byteArrayOf()
        val echoed = BinaryEcho.roundTrip(original)

        assertEquals(0, echoed.size)
        assertNotSame(original, echoed)
    }

    @Test
    fun acceptsExactlyOneFullMessageAndRejectsOneExtraByte() {
        val full = ByteArray(SessionLimits.MAX_MESSAGE_BYTES) { index -> (index % PATTERN_PERIOD).toByte() }
        assertContentEquals(full, BinaryEcho.roundTrip(full))

        val oversized = ByteArray(SessionLimits.MAX_MESSAGE_BYTES + 1)
        assertFailsWith<IllegalArgumentException> { BinaryEcho.roundTrip(oversized) }
    }

    private companion object {

        private const val PATTERN_PERIOD = 251
        private val HEX_PATTERN = byteArrayOf(0x00, 0x7f, -0x80, -0x01, 0x00)
    }
}
