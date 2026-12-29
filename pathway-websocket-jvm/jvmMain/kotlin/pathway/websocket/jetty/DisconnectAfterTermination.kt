package pathway.websocket.jetty

import org.eclipse.jetty.websocket.api.Session

internal fun Session.disconnectAfterTermination() {
    try {
        disconnect()
    } catch (_: RuntimeException) {
        // The peer is already terminal. A failed engine abort must not interrupt cancellation of the remaining peers.
    }
}
