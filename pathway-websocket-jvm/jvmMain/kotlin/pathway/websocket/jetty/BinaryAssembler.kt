package pathway.websocket.jetty

import java.nio.ByteBuffer
import org.eclipse.jetty.websocket.api.StatusCode
import pathway.session.OfferResult
import pathway.session.WebSocketSession

internal class BinaryAssembler(private val hub: SocketHub) {

    private var scratch: ByteArray? = null
    private var used = 0
    private var parts = 0
    private var started = 0L

    val isActive: Boolean
        get() = scratch != null

    fun isExpired(now: Long): Boolean = isActive && now - started >= hub.options.assemblyTimeout.inWholeNanoseconds

    fun add(part: ByteBuffer, isLast: Boolean, core: WebSocketSession): Int? {
        val now = System.nanoTime()
        if (parts >= hub.options.maxParts || isExpired(now)) return StatusCode.POLICY_VIOLATION
        if (part.remaining() > core.messageLimit - used) return StatusCode.MESSAGE_TOO_LARGE

        val count = part.remaining()
        val total = used + count
        if (isLast && !hub.canReceive(total, core.inbound.bytes, core.inbound.messages)) return StatusCode.TRY_AGAIN_LATER

        if (!isLast && !isActive) {
            // Reserve the entire message capacity once. Many partial messages cannot allocate beyond this separate process share.
            if (!hub.reserveAssembly(core.messageLimit)) return StatusCode.TRY_AGAIN_LATER
            try {
                scratch = ByteArray(core.messageLimit)
                started = now
            } catch (failure: OutOfMemoryError) {
                hub.releaseAssembly(core.messageLimit)
                throw failure
            }
        }

        parts++
        val buffer = scratch
        if (buffer != null) part.get(buffer, used, count)
        used = total
        if (!isLast) return null

        try {
            // The engine recycles the supplied buffer after the callback. Nothing from Jetty crosses the portable boundary.
            val complete = buffer?.copyOf(total) ?: ByteArray(total).also { assembled -> part.get(assembled) }
            if (core.receiveBinary(complete) == OfferResult.WOULD_BLOCK) return StatusCode.TRY_AGAIN_LATER
        } finally {
            clear()
        }

        return null
    }

    fun clear() {
        val buffer = scratch
        if (buffer != null) hub.releaseAssembly(buffer.size)
        scratch = null
        parts = 0
        used = 0
    }
}
