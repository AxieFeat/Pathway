package pathway.session

/**
 * First terminal reason observed by the owner. Never overwritten by late callbacks.
 */
public enum class CloseReason {

    /**
     * The peer closed after a local close request and all local writes had drained.
     */
    GRACEFUL,

    /**
     * The peer closed an open connection.
     */
    PEER_CLOSED,

    /**
     * The owner cancelled the session.
     */
    CANCELLED,

    /**
     * A local adapter write failed.
     */
    WRITE_FAILED,

    /**
     * A peer supplied text to a binary-only session.
     */
    TEXT_MESSAGE,

    /**
     * The reassembled incoming message exceeded the limit.
     */
    MESSAGE_TOO_LARGE,

    /**
     * A queued or in-flight message exceeded its residence deadline.
     */
    BACKLOG_EXPIRED,

    /**
     * The peer did not finish the closing handshake during the grace period.
     */
    CLOSE_TIMEOUT,
}
