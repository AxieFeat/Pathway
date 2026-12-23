package pathway.session

/**
 * Read-only bytes confined to the session owner. A read borrow expires at callback return or terminal close;
 * a write borrow expires at local completion, failure or terminal close. Use [copy] to keep a detached value.
 */
public interface BorrowedBytes {

    /**
     * Number of accessible payload bytes.
     *
     * @throws IllegalStateException If the borrow has ended.
     */
    @get:Throws(IllegalStateException::class)
    public val size: Int

    /**
     * Reads one byte without copying the message.
     *
     * @param index Zero-based offset into the payload.
     *
     * @return Byte at the requested offset.
     *
     * @throws IllegalStateException If the borrow has ended.
     * @throws IndexOutOfBoundsException If the offset is outside the payload.
     */
    @Throws(IllegalStateException::class, IndexOutOfBoundsException::class)
    public operator fun get(index: Int): Byte

    /**
     * Copies the entire message into existing caller-owned storage; invalid ranges are rejected before writing.
     *
     * @param destination Buffer to receive the bytes.
     * @param destinationOffset Starting offset in the destination.
     *
     * @throws IllegalStateException If the borrow has ended.
     * @throws IllegalArgumentException If the offset or available destination space is invalid.
     */
    @Throws(IllegalStateException::class, IllegalArgumentException::class)
    public fun copyInto(destination: ByteArray, destinationOffset: Int = 0)

    /**
     * Takes an independent copy. Its memory and lifetime belong to the caller.
     *
     * @return New byte array containing the message.
     *
     * @throws IllegalStateException If the borrow has ended.
     */
    @Throws(IllegalStateException::class)
    public fun copy(): ByteArray
}
