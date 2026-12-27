package pathway.websocket

import java.util.concurrent.CompletionStage
import pathway.session.OfferResult

/**
 * Thread-safe JVM facade for one ordered binary connection. Neither a write result nor termination is an application receipt.
 */
public interface SocketPeer {

    /**
     * Completes after local cleanup with the closing status, or 1006 for an abnormal disconnection.
     * A returned future cannot control transport completion. Blocking continuations must use an application executor,
     * not the completing I/O or timer thread.
     */
    public val termination: CompletionStage<Int>

    /**
     * Offers a complete payload. The caller may immediately reuse its array.
     *
     * @param payload Caller-owned complete message.
     *
     * @return Local admission result.
     *
     * @throws IllegalArgumentException If the open connection cannot accept this message size.
     */
    @Throws(IllegalArgumentException::class)
    public fun send(payload: ByteArray): OfferResult

    /**
     * Removes one incoming message without blocking. Empty messages are valid and distinct from null.
     *
     * @return A detached, caller-owned array, or null when no message is ready.
     */
    public fun poll(): ByteArray?

    /**
     * Drains accepted local writes, sends a standard close frame, and bounds the wait for the other endpoint.
     */
    public fun requestClose()

    /**
     * Immediately releases the portable byte and message leases and aborts the underlying connection.
     * An established connection retains its platform admission while the first disconnect invocation runs.
     */
    public fun cancel()
}
