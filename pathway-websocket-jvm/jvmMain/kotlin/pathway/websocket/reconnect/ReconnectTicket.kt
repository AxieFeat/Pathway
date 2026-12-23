package pathway.websocket.reconnect

import java.util.concurrent.CompletionStage
import pathway.websocket.SocketPeer

/**
 * One explicitly requested acquisition. No messages from a previous connection are stored, replayed or acknowledged.
 */
public interface ReconnectTicket {

    /**
     * Receives an independently owned peer on success or a terminal failure. The returned stage cannot stop the native dial.
     * The caller must negotiate and release the delivered peer separately.
     */
    public val connection: CompletionStage<SocketPeer>

    /**
     * Cancels this ticket's pending dial and scheduled wake. It never closes an already transferred peer or a newer ticket.
     */
    public fun cancel()
}
