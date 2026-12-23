package pathway.session

/**
 * Live count of local payloads, including messages borrowed by a reader or handed to a writer.
 * These are not measurements of socket buffers, heap overhead or remote delivery.
 */
public interface QueueLoad {

    /**
     * Payload bytes still owned by this queue.
     */
    public val bytes: Int

    /**
     * Messages still owned by this queue, including zero-length payloads.
     */
    public val messages: Int
}
