package pathway.websocket.jetty

import org.eclipse.jetty.websocket.api.Callback

/**
 * Completes one borrowed ping frame exactly once, whether the native PONG writer completes inline or later.
 *
 * @param hub Owner of the peer and demand state.
 * @param peer Exact peer that received the ping.
 * @param input Native callback owning the borrowed inbound frame.
 * @param cancel Terminal transport failure after a writer or acknowledgement refusal.
 */
internal class PongCompletion(
    private val hub: SocketHub,
    private val peer: PeerState,
    private val input: Callback,
    private val cancel: () -> Unit,
) {

    private var completed = false

    val reply = Callback.from({ succeed() }, { cause -> fail(cause) })

    fun submissionFailed(failure: RuntimeException) {
        // A synchronous engine call can have already invoked its completion. Never acknowledge the input twice.
        if (failOnce(failure)) return

        cancelPreserving(failure)
        throw failure
    }

    private fun succeed() {
        if (!claim()) return
        try {
            // Keep the demand reserved through the borrowed input acknowledgement, not just the native send.
            input.succeed()
            synchronized(hub) { peer.isDemanded = false }
            hub.wake()
        } catch (failure: Throwable) {
            cancelPreserving(failure)
            throw failure
        }
    }

    private fun fail(cause: Throwable) {
        failOnce(cause)
    }

    private fun failOnce(cause: Throwable): Boolean {
        if (!claim()) return false
        try {
            input.fail(cause)
        } catch (failure: Throwable) {
            // A throwing input callback must not bypass peer termination or replace its own exception.
            cancelPreserving(failure)
            throw failure
        }
        cancel()

        return true
    }

    private fun claim(): Boolean = synchronized(hub) {
        if (completed) return@synchronized false
        completed = true

        true
    }

    private fun cancelPreserving(failure: Throwable) {
        try {
            cancel()
        } catch (closing: Throwable) {
            if (closing !== failure) failure.addSuppressed(closing)
        }
    }
}
