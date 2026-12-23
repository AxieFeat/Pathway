package pathway.session.reconnect

/**
 * Terminal outcome for one acquisition episode. No terminal state can be restarted or spend more attempts.
 */
public enum class ReconnectStop {

    CONNECTED,
    CANCELLED,
    ATTEMPTS_EXHAUSTED,
    TOTAL_DEADLINE,
    PERMANENT_FAILURE,
}
