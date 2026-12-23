package pathway.websocket

import java.time.Duration
import org.eclipse.jetty.websocket.api.Configurable

internal object JettyConfiguration {

    const val ACCEPTORS = 1
    const val SELECTORS = 1

    private const val CONTROL_FRAME_BYTES = 125L
    private const val OUTPUT_FRAMES = 2

    fun apply(target: Configurable, options: SocketOptions) {
        val maximum = options.session.messageBytes.toLong()
        target.maxBinaryMessageSize = maximum
        target.maxTextMessageSize = maximum
        target.maxFrameSize = maxOf(CONTROL_FRAME_BYTES, maximum)
        target.maxOutgoingFrames = OUTPUT_FRAMES
        target.idleTimeout = Duration.ofMillis(options.idleTimeout.inWholeMilliseconds)
    }
}
