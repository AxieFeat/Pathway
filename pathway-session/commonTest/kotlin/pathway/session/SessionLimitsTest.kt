package pathway.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

internal class SessionLimitsTest {

    @Test
    fun defaultsAdmitOneCompleteMessageWithoutSpendingTheWholeQueue() {
        val limits = SessionLimits()

        assertEquals(MESSAGE_BYTES, limits.messageBytes)
        assertEquals(INBOUND_BYTES, limits.inboundBytes)
        assertEquals(OUTBOUND_BYTES, limits.outboundBytes)
        assertEquals(DEFAULT_AGE, limits.maxAge)
    }

    @Test
    fun sizeAndCountBoundsCannotDisableAccounting() {
        val limits = SessionLimits()

        assertFailsWith<IllegalArgumentException> { limits.copy(messageBytes = 0) }
        assertFailsWith<IllegalArgumentException> { limits.copy(messageBytes = MESSAGE_BYTES + 1) }
        assertFailsWith<IllegalArgumentException> { limits.copy(inboundBytes = MESSAGE_BYTES - 1) }
        assertFailsWith<IllegalArgumentException> { limits.copy(outboundBytes = MESSAGE_BYTES - 1) }
        assertFailsWith<IllegalArgumentException> { limits.copy(messagesPerDirection = 0) }
    }

    @Test
    fun retentionAndCloseDeadlinesMustBeFiniteAndPositive() {
        val limits = SessionLimits()

        assertFailsWith<IllegalArgumentException> { limits.copy(maxAge = Duration.INFINITE) }
        assertFailsWith<IllegalArgumentException> { limits.copy(maxAge = Duration.ZERO) }
        assertFailsWith<IllegalArgumentException> { limits.copy(closeGrace = Duration.INFINITE) }
        assertFailsWith<IllegalArgumentException> { limits.copy(closeGrace = -DEFAULT_AGE) }
    }

    private companion object {

        private const val MESSAGE_BYTES = 65_536
        private const val INBOUND_BYTES = 131_072
        private const val OUTBOUND_BYTES = 262_144
        private val DEFAULT_AGE = 200.milliseconds
    }
}
