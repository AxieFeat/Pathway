package pathway.session

/**
 * Exclusive handle for one local adapter write. All operations run on the session owner;
 * both terminal notifications are idempotent and late notifications have no effect.
 */
public interface OutboundWrite {

    /**
     * Borrowed read-only payload, valid until the write or session terminates.
     */
    public val bytes: BorrowedBytes

    /**
     * Reports local write completion. This is not a remote acknowledgement.
     */
    public fun complete()

    /**
     * Reports an unsuccessful local write and terminates the session without replaying it.
     */
    public fun fail()
}
