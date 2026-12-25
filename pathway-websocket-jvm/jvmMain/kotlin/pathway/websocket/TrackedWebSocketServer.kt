package pathway.websocket

/**
 * Listening endpoint started with explicit tracked-write admission. Every accepted peer implements [TrackedSocketPeer].
 */
public interface TrackedWebSocketServer : JvmWebSocketServer {

    /**
     * Current separate writer credit and detached staging accounting.
     */
    public val writerUsage: TrackedWriterUsage
}
