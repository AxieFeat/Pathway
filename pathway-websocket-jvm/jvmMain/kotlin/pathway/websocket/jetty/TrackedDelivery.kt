package pathway.websocket.jetty

import java.nio.ByteBuffer
import org.eclipse.jetty.websocket.api.Callback
import org.eclipse.jetty.websocket.api.StatusCode
import pathway.websocket.TerminationOrigin
import pathway.websocket.jetty.TrackedPeerState.Completion

internal class TrackedDelivery(
    private val hub: SocketHub,
    private val peer: PeerState,
    private val terminate: (Int, TerminationOrigin) -> Unit,
) {

    private val writer = checkNotNull(peer.trackedWriter)

    fun execute(action: EngineAction.Write) {
        val record = checkNotNull(action.tracked)
        val start = synchronized(hub) { writer.start(record).also(::note) }
        if (start != Completion.SEND) {
            observe(start)
            return
        }

        val callback = Callback.from(
            { finish(action, record, true) },
            { _ -> finish(action, record, false) },
        )
        // Only this boundary hands the detached data frame to the native writer.
        // On a synchronous failure whose ownership is unknown, the peer closes but credit remains until an exact
        // callback or terminal endpoint stop. A cancelled old write cannot refund a newer reservation.
        hub.writer.send(action.socket, ByteBuffer.wrap(action.payload), callback)
    }

    private fun finish(action: EngineAction.Write, record: TrackedWrite, success: Boolean) {
        val outcome = synchronized(hub) { writer.callback(record, action.lease, success).also(::note) }
        observe(outcome)
    }

    private fun note(outcome: Completion) {
        when (outcome) {
            Completion.EXPIRED -> peer.noteOrigin(TerminationOrigin.LOCAL_DEADLINE)
            Completion.FAILED -> peer.noteOrigin(TerminationOrigin.TRANSPORT_FAILURE)
            else -> Unit
        }
    }

    private fun observe(outcome: Completion) {
        when (outcome) {
            Completion.FAILED -> terminate(StatusCode.ABNORMAL, TerminationOrigin.TRANSPORT_FAILURE)
            Completion.EXPIRED -> terminate(StatusCode.TRY_AGAIN_LATER, TerminationOrigin.LOCAL_DEADLINE)
            Completion.COMPLETE, Completion.RETIRED -> hub.wake()
            Completion.SEND -> error("Writer was already submitted.")
        }
    }
}
