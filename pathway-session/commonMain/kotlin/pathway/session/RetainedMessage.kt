package pathway.session

import kotlin.time.TimeMark

internal class RetainedMessage(payload: ByteArray, val deadline: TimeMark) : BorrowedBytes {

    val byteCount: Int = payload.size

    private var storage: ByteArray? = payload.copyOf()

    override val size: Int
        get() = liveBytes().size

    override fun get(index: Int): Byte = liveBytes()[index]

    override fun copyInto(destination: ByteArray, destinationOffset: Int) {
        val source = liveBytes()
        // Check with subtraction so an arbitrarily large offset cannot overflow the end index.
        require(destinationOffset >= 0 && destinationOffset <= destination.size - source.size) { INVALID_RANGE }

        source.copyInto(destination, destinationOffset)
    }

    override fun copy(): ByteArray = liveBytes().copyOf()

    fun revoke() {
        // The escaped view must neither read nor keep the potentially large array alive after release.
        storage = null
    }

    private fun liveBytes(): ByteArray = checkNotNull(storage) { EXPIRED_BORROW }

    private companion object {

        private const val INVALID_RANGE = "Destination range cannot hold the full message."
        private const val EXPIRED_BORROW = "Message borrow has ended."
    }
}
