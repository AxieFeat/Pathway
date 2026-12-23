package pathway.session

/**
 * Lifecycle after a platform adapter has completed its connection handshake.
 */
public enum class SessionState {

    /**
     * Can accept and deliver complete binary messages.
     */
    OPEN,

    /**
     * Rejects new messages; old writes may drain before the closing handshake finishes.
     */
    CLOSING,

    /**
     * All local messages and the admission slot have been released.
     */
    CLOSED,
}
