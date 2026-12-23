package pathway.websocket

import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import org.eclipse.jetty.websocket.api.Callback
import org.eclipse.jetty.websocket.api.Frame
import org.eclipse.jetty.websocket.api.Session
import org.eclipse.jetty.websocket.api.StatusCode
import org.eclipse.jetty.websocket.api.exceptions.CloseException
import pathway.session.OfferResult
import pathway.session.WebSocketSession

internal class JettyPeer(
    private val hub: SocketHub,
    core: WebSocketSession,
    private val isInbound: Boolean,
) : SocketPeer, Session.Listener {

    private val peer = PeerState(hub, core)
    private val closed = CompletableFuture<Int>()
    private val reader = JettyReadEvents(hub, peer, ::cancel)

    override val termination: CompletionStage<Int> = closed.minimalCompletionStage()

    override fun send(payload: ByteArray): OfferResult {
        val result = synchronized(hub) { peer.core.send(payload) }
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
        synchronized(hub) { peer.core.requestClose() }
        hub.wake()
    }

    override fun cancel() {
        finish(StatusCode.ABNORMAL, isAbort = true)
    }

    override fun onWebSocketOpen(session: Session) {
        val rejected = synchronized(hub) {
            if (!peer.isDone) {
                peer.socket = session
                if (isInbound) hub.admit(this)
            }
            peer.isDone
        }

        if (rejected) session.disconnect() else hub.wake()
    }

    override fun onWebSocketFrame(frame: Frame, callback: Callback) {
        reader.accept(frame, callback)
    }

    override fun onWebSocketError(cause: Throwable) {
        if (cause is CloseException) {
            // The engine has already initiated its protocol close; do not replace that frame with a disconnect.
            synchronized(hub) { peer.engineIsClosing(cause.statusCode) }
            hub.wake()
        } else {
            finish(StatusCode.ABNORMAL, isAbort = true)
        }
    }

    override fun onWebSocketClose(statusCode: Int, reason: String?, callback: Callback) {
        callback.succeed()
        finish(statusCode, isAbort = false)
    }

    fun drive() {
        // One demand and one write may be issued in this pass; other peers cannot be starved by a long local queue.
        repeat(STEPS_PER_PEER) {
            val action = synchronized(hub) { peer.next() } ?: return
            try {
                execute(action)
            } catch (_: RuntimeException) {
                cancel()
                return
            }
        }
    }

    private fun execute(action: EngineAction) {
        when (action) {
            is EngineAction.Read -> action.socket.demand()
            is EngineAction.Write -> {
                val callback = Callback.from(
                    {
                        synchronized(hub) { action.lease.complete() }
                        hub.wake()
                    },
                    { _ ->
                        synchronized(hub) { action.lease.fail() }
                        finish(StatusCode.ABNORMAL, isAbort = true)
                    },
                )
                action.socket.sendBinary(ByteBuffer.wrap(action.payload), callback)
            }
            is EngineAction.Close -> action.socket.close(action.code, "", Callback.from({}, { _ -> cancel() }))
            is EngineAction.Abort -> finish(action.code, isAbort = true)
        }
    }

    private fun finish(code: Int, isAbort: Boolean) {
        val (socket, result) = synchronized(hub) {
            if (peer.isDone) return
            peer.isDone = true
            peer.assembler.clear()
            if (isAbort) peer.core.cancel() else peer.core.peerClosed()
            hub.forget(this)

            val remote = peer.socket
            peer.socket = null
            remote to (peer.localCode ?: code)
        }

        try {
            if (isAbort) socket?.disconnect()
        } finally {
            // A dependent application callback must never run while the group owner lock is held.
            closed.complete(result)
        }
    }

    private companion object {

        private const val STEPS_PER_PEER = 2
    }
}
