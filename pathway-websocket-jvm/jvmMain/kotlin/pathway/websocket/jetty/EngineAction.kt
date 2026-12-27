package pathway.websocket.jetty

import org.eclipse.jetty.websocket.api.Session
import pathway.session.OutboundWrite

internal sealed interface EngineAction {

    data class Read(val socket: Session) : EngineAction

    data class Write(val socket: Session, val lease: OutboundWrite, val payload: ByteArray, val tracked: TrackedWrite? = null) : EngineAction

    data class Close(val socket: Session, val code: Int) : EngineAction

    data class Abort(val code: Int) : EngineAction
}
