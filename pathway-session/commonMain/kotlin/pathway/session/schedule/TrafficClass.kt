package pathway.session.schedule

/**
 * Local classification of an unstamped outbound intent, not a wire flag or remote acknowledgement.
 * Reliable classes never supersede accepted entries; only unclaimed replaceable entries may expire or supersede.
 */
public enum class TrafficClass {

    /**
     * Short local deadline and dedicated hard reservation.
     */
    CONTROL,

    /**
     * Ordinary reliable intent; expiry is terminal rather than silent loss.
     */
    RELIABLE,

    /**
     * Pending values may be superseded by the same optional key or expire.
     */
    REPLACEABLE,

    /**
     * Reliable bulk intent with its own weighted service turns.
     */
    BULK,
}
