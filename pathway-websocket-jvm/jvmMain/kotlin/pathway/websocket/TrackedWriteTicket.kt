package pathway.websocket

/**
 * Read-only, thread-safe observation of one accepted tracked write. No application callback runs on the writer.
 */
public interface TrackedWriteTicket {

    /**
     * Current local state, not a remote receipt.
     */
    public val state: TrackedWriteState
}
