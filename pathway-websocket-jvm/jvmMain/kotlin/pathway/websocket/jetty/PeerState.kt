package pathway.websocket.jetty

import java.nio.ByteBuffer
import org.eclipse.jetty.websocket.api.Session
import org.eclipse.jetty.websocket.api.StatusCode
import pathway.session.CloseReason
import pathway.session.OutboundWrite
import pathway.session.SessionState
import pathway.session.WebSocketSession
import pathway.websocket.TerminationOrigin

internal class PeerState(private val hub: SocketHub, val core: WebSocketSession) {

    val assembler = BinaryAssembler(hub)
    val trackedWriter = if (hub.isTracked) TrackedPeerState(hub, core) else null

    var origin: TerminationOrigin? = null
        private set

    var socket: Session? = null
    var isDone = false
    var isDemanded = false
    var localCode: Int? = null

    private val started = System.nanoTime()
    private var closeStarted: Long? = null

    fun receive(payload: ByteBuffer, isLast: Boolean) {
        isDemanded = false
        if (isDone || core.state != SessionState.OPEN) return

        val rejection = assembler.add(payload, isLast, core)
        if (rejection != null) reject(rejection)
    }

    fun noteOrigin(value: TerminationOrigin) {
        if (origin == null) origin = value
    }

    fun failWrite(lease: OutboundWrite) {
        // Record engine provenance in the owner section that retires the portable lease.
        noteOrigin(TerminationOrigin.TRANSPORT_FAILURE)
        lease.fail()
    }

    fun reject(code: Int) {
        if (isDone || localCode != null) return

        noteOrigin(TerminationOrigin.LOCAL_POLICY)
        localCode = code
        assembler.clear()
        if (code == StatusCode.BAD_DATA) core.receiveText() else core.cancel()
    }

    fun engineIsClosing(code: Int) {
        reject(code)
        if (closeStarted == null) closeStarted = System.nanoTime()
    }

    fun next(): EngineAction? {
        if (isDone) return null
        val now = System.nanoTime()
        val remote = socket ?: return pendingHandshake(now)
        core.tick()
        if (trackedWriter?.expired() == true) {
            noteOrigin(TerminationOrigin.LOCAL_DEADLINE)
            return EngineAction.Abort(StatusCode.TRY_AGAIN_LATER)
        }
        if (assembler.isExpired(now)) reject(StatusCode.POLICY_VIOLATION)
        if (core.state != SessionState.OPEN) assembler.clear()

        val sent = closeStarted
        if (sent != null && now - sent >= hub.options.session.closeGrace.inWholeNanoseconds) {
            return EngineAction.Abort(localCode ?: StatusCode.ABNORMAL)
        }
        if (core.closeReason == CloseReason.CLOSE_TIMEOUT) {
            noteOrigin(TerminationOrigin.LOCAL_DEADLINE)
            return EngineAction.Abort(StatusCode.ABNORMAL)
        }

        if (localCode == null && core.state == SessionState.CLOSED) {
            when (core.closeReason) {
                CloseReason.BACKLOG_EXPIRED -> noteOrigin(TerminationOrigin.LOCAL_DEADLINE)
                CloseReason.WRITE_FAILED -> noteOrigin(TerminationOrigin.TRANSPORT_FAILURE)
                else -> Unit
            }
            localCode = when (core.closeReason) {
                CloseReason.BACKLOG_EXPIRED -> StatusCode.TRY_AGAIN_LATER
                CloseReason.MESSAGE_TOO_LARGE -> StatusCode.MESSAGE_TOO_LARGE
                CloseReason.TEXT_MESSAGE -> StatusCode.BAD_DATA
                else -> StatusCode.SERVER_ERROR
            }
        }

        val close = localCode ?: if (core.isReadyToClose) StatusCode.NORMAL else null
        if (close != null && sent == null) {
            closeStarted = now
            return EngineAction.Close(remote, close)
        }

        val canRead = core.state != SessionState.OPEN || assembler.isActive ||
                hub.canReceive(MINIMUM_READ_CREDIT, core.inbound.bytes, core.inbound.messages)
        if (!isDemanded && canRead) {
            isDemanded = true
            return EngineAction.Read(remote)
        }
        if (close != null || sent != null) return null

        val lease = core.nextWrite() ?: return null

        // The asynchronous engine may read past cancellation. Its detached staging holds at most one whole write per peer.
        val payload = try {
            lease.bytes.copy()
        } catch (failure: OutOfMemoryError) {
            trackedWriter?.terminate(TerminationOrigin.TRANSPORT_FAILURE)
            core.cancel()
            throw failure
        }

        return EngineAction.Write(remote, lease, payload, trackedWriter?.detach())
    }

    private fun pendingHandshake(now: Long): EngineAction? {
        if (now - started >= hub.options.connectTimeout.inWholeNanoseconds) {
            noteOrigin(TerminationOrigin.LOCAL_DEADLINE)
            return EngineAction.Abort(StatusCode.ABNORMAL)
        }

        return null
    }

    private companion object {

        private const val MINIMUM_READ_CREDIT = 1
    }
}
