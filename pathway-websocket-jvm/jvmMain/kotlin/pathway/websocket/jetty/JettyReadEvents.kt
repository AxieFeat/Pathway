package pathway.websocket.jetty

import java.nio.ByteBuffer
import org.eclipse.jetty.websocket.api.Callback
import org.eclipse.jetty.websocket.api.Frame
import org.eclipse.jetty.websocket.api.StatusCode
import pathway.websocket.TerminationOrigin

internal class JettyReadEvents(
    private val hub: SocketHub,
    private val peer: PeerState,
    private val cancel: () -> Unit,
) {

    fun accept(frame: Frame, callback: Callback) {
        // Use the engine's decoded events, not its partial-message sink: that sink skips empty nonfinal frames.
        val type = Frame.Type.from(frame.effectiveOpCode)
        if (type == Frame.Type.PING) {
            respondToPing(frame.payload, callback)
            return
        }

        try {
            synchronized(hub) {
                when (type) {
                    Frame.Type.BINARY -> peer.receive(frame.payload, frame.isFin)
                    Frame.Type.TEXT -> {
                        peer.isDemanded = false
                        peer.reject(StatusCode.BAD_DATA)
                    }
                    Frame.Type.CLOSE -> {
                        peer.noteOrigin(TerminationOrigin.PEER_CLOSE)
                        peer.core.peerClosed()
                        peer.engineIsClosing(frame.closeStatus?.statusCode() ?: StatusCode.NO_CODE)
                    }
                    Frame.Type.PONG -> peer.isDemanded = false
                    Frame.Type.CONTINUATION -> peer.reject(StatusCode.PROTOCOL)
                    Frame.Type.PING -> error(UNEXPECTED_PING)
                }
            }
        } finally {
            // For a CLOSE, acknowledging this event lets Jetty perform its normal closing handshake.
            callback.succeed()
            hub.wake()
        }
    }

    private fun respondToPing(payload: ByteBuffer, callback: Callback) {
        val socket = synchronized(hub) { peer.socket }
        if (socket == null) {
            callback.succeed()
            return
        }

        // The input remains borrowed until the matching PONG write and acknowledgement finish.
        val completion = PongCompletion(hub, peer, callback, cancel)
        try {
            socket.sendPong(payload, completion.reply)
        } catch (failure: Throwable) {
            completion.submissionFailed(failure)
        }
    }

    private companion object {

        private const val UNEXPECTED_PING = "Ping must be answered on its dedicated callback path."
    }
}
