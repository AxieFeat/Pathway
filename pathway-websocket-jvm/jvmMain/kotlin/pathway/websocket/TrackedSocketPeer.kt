package pathway.websocket

import kotlin.time.TimeMark

/**
 * Explicitly selected thread-safe single-write transport facade. The underlying data stream remains reliable and ordered.
 * Legacy [send] on a tracked peer uses the same single-write admission and the session's default local age.
 */
public interface TrackedSocketPeer : SocketPeer {

    /**
     * Monotonic mark captured on actual transport establishment, before peer publication.
     */
    public val openedAt: TimeMark

    /**
     * First known terminal detail, published before the inherited termination stage completes, otherwise null.
     */
    public val terminationDetail: TransportTermination?

    /**
     * Actual established transport security. True only for actual TLS on the configured listener or verified WSS client.
     * This is not client-certificate or application authentication and remains false for plaintext loopback.
     */
    public val secureTransport: Boolean

    /**
     * Offers one complete already encoded message, without reordering or replacing it. The original owner deadline stays
     * attached through local engine completion or terminal refusal. WouldBlock and Expired transfer no payload ownership.
     *
     * @param payload Caller-owned complete message.
     * @param deadline Original monotonic local admission deadline.
     * @param reservedBytes Conservative original reservation, no smaller than the actual message.
     * @return Immediate disposition and, if accepted, pollable local write ticket.
     * @throws IllegalArgumentException If the size or reservation exceeds the configured complete message limit.
     */
    @Throws(IllegalArgumentException::class)
    public fun offerTracked(payload: ByteArray, deadline: TimeMark, reservedBytes: Int): TrackedOffer
}
