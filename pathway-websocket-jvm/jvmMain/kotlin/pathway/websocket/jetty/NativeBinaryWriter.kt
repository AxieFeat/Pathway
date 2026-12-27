package pathway.websocket.jetty

import java.nio.ByteBuffer
import org.eclipse.jetty.websocket.api.Callback
import org.eclipse.jetty.websocket.api.Session

/**
 * Internal engine delegation seam. Production always invokes the real writer directly.
 */
internal fun interface NativeBinaryWriter {

    fun send(socket: Session, payload: ByteBuffer, callback: Callback)

    companion object {

        val DIRECT = NativeBinaryWriter { socket, payload, callback -> socket.sendBinary(payload, callback) }
    }
}
