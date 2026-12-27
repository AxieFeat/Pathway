package pathway.websocket.reconnect

import java.net.URI
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import pathway.session.reconnect.ReconnectEpisode
import pathway.session.reconnect.ReconnectFailure
import pathway.session.reconnect.ReconnectJitter
import pathway.session.reconnect.ReconnectPolicy
import pathway.session.reconnect.ReconnectStep
import pathway.session.reconnect.ReconnectStop
import pathway.websocket.JvmWebSocketClient
import pathway.websocket.SocketPeer
import pathway.websocket.jetty.DialFailureClassifier

internal class ReconnectRun(
    private val client: JvmWebSocketClient,
    private val target: URI,
    policy: ReconnectPolicy,
    jitter: ReconnectJitter,
    private val released: (ReconnectRun) -> Unit,
) : ReconnectTicket {

    private val started = System.nanoTime()
    private val episode = ReconnectEpisode(policy, jitter)
    private val result = CompletableFuture<SocketPeer>()
    private var dispatched: ReconnectStep? = null
    private var alarm: ScheduledFuture<*>? = null
    private var pending: CompletableFuture<SocketPeer>? = null
    private var last: ReconnectFailure? = null
    private var cause: Throwable? = null
    private var isDone = false

    override val connection: CompletionStage<SocketPeer> = result.minimalCompletionStage()

    fun start(previous: ReconnectFailure?) {
        if (previous != null && !previous.retryable) {
            synchronized(this) { last = previous }
            finish(if (previous == ReconnectFailure.CANCELLED) ReconnectStop.CANCELLED else ReconnectStop.PERMANENT_FAILURE)
        } else {
            val next = synchronized(this) {
                if (isDone) return
                episode.poll(elapsed())
            }
            dispatch(next)
        }
    }

    override fun cancel() {
        finish(ReconnectStop.CANCELLED)
    }

    private fun dispatch(step: ReconnectStep) {
        val prior = synchronized(this) {
            if (isDone || episode.step !== step || dispatched === step) return
            dispatched = step
            alarm?.cancel(false)
            alarm = null
            when (step) {
                is ReconnectStep.Attempt -> arm(step, step.expiresAtMillis)
                is ReconnectStep.Waiting -> arm(step, step.atMillis)
                is ReconnectStep.Finished -> Unit
            }
            pending.also { pending = null }
        }
        prior?.cancel(true)
        when (step) {
            is ReconnectStep.Attempt -> dial(step)
            is ReconnectStep.Waiting -> Unit
            is ReconnectStep.Finished -> if (step.reason != ReconnectStop.CONNECTED) finish(step.reason)
        }
    }

    private fun arm(step: ReconnectStep, due: Long) {
        val delay = maxOf(0L, due - elapsed())
        alarm = ReconnectTimers.clock.schedule({ tick(step, due) }, delay, TimeUnit.MILLISECONDS)
    }

    private fun tick(expected: ReconnectStep, due: Long) {
        val next = try {
            synchronized(this) {
                if (isDone || episode.step !== expected) return
                val now = elapsed()
                if (now < due) {
                    arm(expected, due)
                    return
                }
                if (expected is ReconnectStep.Attempt) {
                    last = ReconnectFailure.TIMEOUT
                    cause = TimeoutException(ATTEMPT_TIMEOUT)
                }
                episode.poll(now)
            }
        } catch (failure: RuntimeException) {
            invalidPolicy(failure)
            return
        }
        dispatch(next)
    }

    private fun dial(attempt: ReconnectStep.Attempt) {
        synchronized(this) { if (isDone || episode.step !== attempt) return }
        val native = try {
            client.connect(target)
        } catch (failure: Exception) {
            failed(attempt, failure)
            return
        }
        val keep = synchronized(this) {
            val valid = !isDone && episode.step === attempt
            if (valid) pending = native
            valid
        }
        native.whenComplete { peer, error ->
            if (error == null) succeeded(attempt, peer) else failed(attempt, error)
        }
        if (!keep) native.cancel(true)
    }

    private fun succeeded(attempt: ReconnectStep.Attempt, peer: SocketPeer) {
        val decision = try {
            synchronized(this) {
                if (isDone || episode.step !== attempt) null else episode.connected(attempt, elapsed()) to episode.step
            }
        } catch (failure: RuntimeException) {
            peer.cancel()
            invalidPolicy(failure)
            return
        }
        if (decision?.first == true) {
            finish(ReconnectStop.CONNECTED, peer)
        } else {
            peer.cancel()
            if (decision != null) dispatch(decision.second)
        }
    }

    private fun failed(attempt: ReconnectStep.Attempt, error: Throwable) {
        val next = try {
            synchronized(this) {
                if (isDone || episode.step !== attempt) return
                val kind = DialFailureClassifier.classify(error)
                last = kind
                cause = error
                episode.failed(attempt, kind, elapsed())
            }
        } catch (failure: RuntimeException) {
            invalidPolicy(failure)
            return
        }
        dispatch(next)
    }

    private fun invalidPolicy(error: RuntimeException) {
        synchronized(this) {
            last = ReconnectFailure.REFUSED
            cause = error
        }
        finish(ReconnectStop.PERMANENT_FAILURE)
    }

    private fun finish(reason: ReconnectStop, peer: SocketPeer? = null) {
        val terminal = synchronized(this) {
            if (isDone) null else {
                isDone = true
                if (reason == ReconnectStop.CANCELLED) episode.cancel()
                alarm?.cancel(false)
                alarm = null
                val failure = if (reason == ReconnectStop.CONNECTED) null else ReconnectException(reason, episode.attempts, last, cause)
                (pending to failure).also { pending = null }
            }
        }
        if (terminal == null) {
            peer?.cancel()
            return
        }
        if (peer == null) terminal.first?.cancel(true)
        released(this)
        // Blocking application continuations must not occupy the one shared deadline timer or a transport I/O thread.
        CompletableFuture.runAsync {
            if (peer != null) result.complete(peer) else if (reason == ReconnectStop.CANCELLED) result.cancel(false)
            else result.completeExceptionally(terminal.second)
        }
    }

    private fun elapsed(): Long = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)

    private companion object {

        private const val ATTEMPT_TIMEOUT = "The bounded connection attempt expired."
    }
}
