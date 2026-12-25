package pathway.session.schedule

/**
 * Local admission of an unstamped value. Accepted does not acknowledge the native writer or the remote application.
 */
public enum class ScheduleOffer {

    ACCEPTED,

    /**
     * The old unclaimed replaceable value with the same key was retired atomically.
     */
    REPLACED,

    /**
     * A value that fits its configured share did not fit the currently available reservation.
     */
    WOULD_BLOCK,

    CLOSED,

    /**
     * The requested reservation cannot ever fit this lane's configured limits.
     */
    TOO_LARGE,

    /**
     * Negative size or a replace key supplied for a nonreplaceable class.
     */
    INVALID,
}
