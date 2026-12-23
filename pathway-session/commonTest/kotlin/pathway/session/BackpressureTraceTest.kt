package pathway.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.TestTimeSource

internal class BackpressureTraceTest {

    @Test
    fun aStoppedWriterAccumulatesNoMorePayloadDuringRepeatedOffers() {
        val group = SessionGroup.create(PEERS, GROUP_BYTES, GROUP_MESSAGES, TestTimeSource())
        val stalled = assertNotNull(group.tryOpen(LIMITS))
        val independent = assertNotNull(group.tryOpen(LIMITS))
        assertEquals(DeliveryGuarantee.ORDERED_RELIABLE, stalled.delivery)

        assertEquals(OfferResult.ACCEPTED, stalled.send(FULL))
        val pending = assertNotNull(stalled.nextWrite())
        repeat(OFFER_COUNT) {
            assertEquals(OfferResult.WOULD_BLOCK, stalled.send(FULL))
            assertEquals(OfferResult.ACCEPTED, independent.receiveBinary(FULL))
            assertTrue(independent.readNext { bytes -> assertEquals(MESSAGE_BYTES, bytes.size) })
        }

        assertEquals(1, group.retainedMessages)
        assertEquals(MESSAGE_BYTES.toLong(), group.retainedBytes)
        pending.complete()
        assertEquals(OfferResult.ACCEPTED, stalled.send(FULL))
        stalled.cancel()
        independent.cancel()
        assertEquals(0, group.retainedMessages)
    }

    private companion object {

        private const val PEERS = 2
        private const val MESSAGE_BYTES = 16
        private const val GROUP_BYTES = 32L
        private const val GROUP_MESSAGES = 2
        private const val OFFER_COUNT = 2_048
        private val FULL = ByteArray(MESSAGE_BYTES)
        private val LIMITS = SessionLimits(MESSAGE_BYTES, MESSAGE_BYTES, MESSAGE_BYTES, GROUP_MESSAGES)
    }
}
