package pathway.session.reconnect

/**
 * Transport-level failure only. Unknown, policy, trust and normal close statuses never start retries implicitly.
 *
 * @property retryable Whether this class permits another bounded acquisition attempt.
 */
public enum class ReconnectFailure(public val retryable: Boolean) {

    TRANSIENT(true),
    TIMEOUT(true),
    BUSY(true),
    NORMAL(false),
    TRUST(false),
    PROTOCOL(false),
    REFUSED(false),
    CANCELLED(false);

    public companion object {

        /**
         * Classifies a previously observed WebSocket closing status using a narrow retry allowlist.
         *
         * @param status Local or remote close code; caller cancellation must be handled separately from abnormal link loss.
         * @return Transport policy category. Unknown and application-specific codes are terminal by default.
         */
        public fun fromCloseStatus(status: Int): ReconnectFailure = when (status) {
            1000 -> NORMAL
            1001, 1006, 1011, 1012, 1014 -> TRANSIENT
            1013 -> BUSY
            1015 -> TRUST
            1002, 1003, 1007, 1008, 1009, 1010 -> PROTOCOL
            else -> REFUSED
        }
    }
}
