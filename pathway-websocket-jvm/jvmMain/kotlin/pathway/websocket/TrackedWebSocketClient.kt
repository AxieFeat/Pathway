package pathway.websocket

/**
 * Client started with explicit tracked-write admission. Every successfully opened peer implements [TrackedSocketPeer].
 */
public interface TrackedWebSocketClient : JvmWebSocketClient {

    /**
     * Current separate writer credit and detached staging accounting.
     */
    public val writerUsage: TrackedWriterUsage
}
