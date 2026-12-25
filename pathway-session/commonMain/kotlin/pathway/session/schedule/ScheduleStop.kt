package pathway.session.schedule

/**
 * First terminal local arbitration cause; a connection owner decides how to close its own transport.
 */
public enum class ScheduleStop {

    /**
     * A control entry exceeded its original deadline.
     */
    CONTROL_EXPIRED,

    /**
     * An unclaimed reliable entry expired.
     */
    RELIABLE_EXPIRED,

    /**
     * An unclaimed reliable bulk entry expired.
     */
    BULK_EXPIRED,

    /**
     * A noncontrol held selection expired; it cannot be silently replaced.
     */
    ACTIVE_EXPIRED,

    /**
     * The selected writer reported a failure.
     */
    WRITE_FAILED,

    /**
     * The owner explicitly retired this arbitration peer.
     */
    CANCELLED,
}
