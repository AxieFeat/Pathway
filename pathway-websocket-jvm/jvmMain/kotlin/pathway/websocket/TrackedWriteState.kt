package pathway.websocket

/**
 * Pollable local writer observation. Every terminal state is permanent; none acknowledges remote execution.
 */
public enum class TrackedWriteState {

    PENDING,

    /**
     * The exact local engine callback succeeded before the original deadline.
     */
    LOCAL_COMPLETE,

    FAILED,
    EXPIRED,
    CANCELLED,
}
