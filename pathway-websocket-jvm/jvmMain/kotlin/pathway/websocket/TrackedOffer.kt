package pathway.websocket

/**
 * Immediate local admission decision for a tracked write.
 */
public sealed interface TrackedOffer {

    /**
     * Actual local admission. The ticket observes a later local writer outcome, never remote processing.
     * @property ticket Pollable local operation.
     */
    public data class Accepted(public val ticket: TrackedWriteTicket) : TrackedOffer

    /**
     * No ownership transferred. An existing accepted write or finite endpoint credit blocked this offer.
     */
    public data object WouldBlock : TrackedOffer

    /**
     * Original deadline already expired, before transferring any payload ownership.
     */
    public data object Expired : TrackedOffer

    /**
     * The peer no longer accepts writes.
     */
    public data object Closed : TrackedOffer
}
