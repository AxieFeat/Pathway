package pathway.session

/**
 * Synchronous admission result. No result acknowledges remote processing.
 */
public enum class OfferResult {

    /**
     * The session owns a snapshot; the caller can reuse its input immediately.
     */
    ACCEPTED,

    /**
     * No ownership transferred. Retry only after capacity becomes available.
     */
    WOULD_BLOCK,

    /**
     * The session is no longer accepting this direction. Do not retry on this session.
     */
    CLOSED,
}
