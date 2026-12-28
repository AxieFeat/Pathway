package pathway.websocket.jetty

import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import org.eclipse.jetty.websocket.api.Callback
import org.eclipse.jetty.websocket.api.Frame
import org.eclipse.jetty.websocket.api.Session
import org.eclipse.jetty.websocket.api.StatusCode
import org.eclipse.jetty.websocket.api.exceptions.CloseException
import pathway.session.OfferResult
import pathway.session.SessionState
import pathway.session.WebSocketSession
import pathway.websocket.SocketPeer
import pathway.websocket.TerminationOrigin
import pathway.websocket.TrackedOffer
import pathway.websocket.TransportTermination

internal open class JettyPeer(
    protected val hub: SocketHub,
    core: WebSocketSession,
    private val isInbound: Boolean,
    private val secureExpected: Boolean = false,
) : SocketPeer, Session.Listener {

    private val peer = PeerState(hub, core)
    private val closed = CompletableFuture<Int>()
    private val reader = JettyReadEvents(hub, peer) {
        finish(StatusCode.ABNORMAL, isAbort = true, origin = TerminationOrigin.TRANSPORT_FAILURE)
    }
    private val trackedDelivery = peer.trackedWriter?.let {
        TrackedDelivery(hub, peer) { code, origin -> finish(code, isAbort = true, origin = origin) }
    }

    @Volatile
    protected var establishedAt: TimeMark? = null
        private set

    @Volatile
    protected var secureAttested = false
        private set

    @Volatile
    protected var terminalDetail: TransportTermination? = null
        private set

    override val termination: CompletionStage<Int> = closed.minimalCompletionStage()

    override fun send(payload: ByteArray): OfferResult {
        val result = synchronized(hub) { peer.core.send(payload) }
        hub.wake()

        return result
    }

    protected fun trackedOffer(payload: ByteArray, deadline: TimeMark, reservedBytes: Int): TrackedOffer {
        val result = synchronized(hub) {
            if (peer.isDone) TrackedOffer.Closed else checkNotNull(peer.trackedWriter).offer(payload, deadline, reservedBytes)
        }
        hub.wake()

        return result
    }

    override fun poll(): ByteArray? {
        var result: ByteArray? = null
        synchronized(hub) {
            peer.core.readNext { view -> result = view.copy() }
        }
        if (result != null) hub.wake()

        return result
    }

    override fun requestClose() {
        synchronized(hub) {
            if (peer.core.state == SessionState.OPEN) peer.noteOrigin(TerminationOrigin.LOCAL_REQUEST)
            peer.core.requestClose()
        }
        hub.wake()
    }

    override fun cancel() {
        finish(StatusCode.ABNORMAL, isAbort = true, origin = TerminationOrigin.LOCAL_CANCEL)
    }

    override fun onWebSocketOpen(session: Session) {
        val rejected = synchronized(hub) {
            if (!peer.isDone) {
                check(peer.socket == null && establishedAt == null)
                establishedAt = TimeSource.Monotonic.markNow()
                peer.socket = session
                secureAttested = secureExpected && session.isSecure
                if (isInbound) hub.admit(this)
            }
            peer.isDone
        }

        if (rejected) session.disconnectAfterTermination() else hub.wake()
    }

    override fun onWebSocketFrame(frame: Frame, callback: Callback) {
        reader.accept(frame, callback)
    }

    override fun onWebSocketError(cause: Throwable) {
        if (cause is CloseException && cause.statusCode != StatusCode.ABNORMAL) {
            // The engine has already initiated its protocol close; do not replace that frame with a disconnect.
            synchronized(hub) {
                peer.noteOrigin(TerminationOrigin.LOCAL_POLICY)
                peer.engineIsClosing(cause.statusCode)
            }
            hub.wake()
        } else {
            finish(StatusCode.ABNORMAL, isAbort = true, origin = TerminationOrigin.TRANSPORT_FAILURE)
        }
    }

    override fun onWebSocketClose(statusCode: Int, reason: String?, callback: Callback) {
        callback.succeed()
        // A genuine engine-only abnormal close cannot be a decoded wire CLOSE. Previously noted local intent still wins.
        val origin = if (statusCode == StatusCode.ABNORMAL) TerminationOrigin.TRANSPORT_FAILURE else TerminationOrigin.UNKNOWN
        finish(statusCode, isAbort = false, origin = origin)
    }

    fun drive() {
        // One demand and one write may be issued in this pass; other peers cannot be starved by a long local queue.
        repeat(STEPS_PER_PEER) {
            try {
                val action = synchronized(hub) { peer.next() } ?: return
                execute(action)
            } catch (_: RuntimeException) {
                finish(StatusCode.ABNORMAL, isAbort = true, origin = TerminationOrigin.TRANSPORT_FAILURE)
                return
            }
        }
    }

    private fun execute(action: EngineAction) {
        when (action) {
            is EngineAction.Read -> action.socket.demand()
            is EngineAction.Write -> {
                if (action.tracked != null) {
                    checkNotNull(trackedDelivery).execute(action)
                    return
                }
                val callback = Callback.from(
                    {
                        synchronized(hub) { action.lease.complete() }
                        hub.wake()
                    },
                    { _ ->
                        synchronized(hub) { peer.failWrite(action.lease) }
                        finish(StatusCode.ABNORMAL, isAbort = true, origin = TerminationOrigin.TRANSPORT_FAILURE)
                    },
                )
                action.socket.sendBinary(ByteBuffer.wrap(action.payload), callback)
            }
            is EngineAction.Close -> action.socket.close(action.code, "", Callback.from({}, { _ ->
                finish(StatusCode.ABNORMAL, isAbort = true, origin = TerminationOrigin.TRANSPORT_FAILURE)
            }))
            is EngineAction.Abort -> finish(action.code, isAbort = true)
        }
    }

    private fun finish(code: Int, isAbort: Boolean, origin: TerminationOrigin = TerminationOrigin.UNKNOWN) {
        val (socket, result) = synchronized(hub) {
            if (peer.isDone) return
            peer.isDone = true
            peer.noteOrigin(origin)
            peer.assembler.clear()
            peer.trackedWriter?.terminate(checkNotNull(peer.origin))
            if (isAbort) peer.core.cancel() else peer.core.peerClosed()
            hub.beginClosing(this)

            val remote = peer.socket
            peer.socket = null
            val status = peer.localCode ?: code
            terminalDetail = TransportTermination(status, checkNotNull(peer.origin))
            remote to status
        }

        try {
            if (isAbort) socket?.disconnectAfterTermination()
        } finally {
            hub.forget(this)
            // A dependent application callback must never run while the group owner lock is held.
            closed.complete(result)
        }
    }

    private companion object {

        private const val STEPS_PER_PEER = 2
    }
}
