package pathway.testkit.network

import java.io.IOException
import java.net.InetSocketAddress
import java.nio.channels.Selector
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel

internal class RelayState(
    private val target: InetSocketAddress,
    private val config: RelayConfig,
    private val listener: ServerSocketChannel,
    private val selector: Selector,
) {

    private val clock = RelayClock()
    private val uplink = FlowMeter()
    private val downlink = FlowMeter()
    private val pairs = mutableSetOf<RelayPair>()
    private val counts = PairMeter()
    private var pauseUp = false
    private var pauseDown = false
    private var outage = false
    private var failure: Throwable? = null

    var stopped = false
        private set

    fun run() {
        try {
            while (true) {
                val wait = synchronized(this) {
                    if (stopped) return
                    consumeSelected()
                    prepare()
                }

                if (wait == Long.MAX_VALUE) selector.select() else selector.select(wait)
            }
        } catch (unexpected: Throwable) {
            synchronized(this) { failure = unexpected }
            throw unexpected
        } finally {
            synchronized(this) { stop() }
            selector.close()
        }
    }

    @Synchronized
    fun snapshot(): RelaySnapshot {
        failure?.let { throw IllegalStateException("Relay worker failed.", it) }

        return counts.snapshot(pairs.size, outage, stopped, uplink.snapshot(), downlink.snapshot())
    }

    @Synchronized
    fun pause(direction: RelayDirection, enabled: Boolean) {
        check(!stopped) { "Relay is closed." }
        if (direction == RelayDirection.UPLINK) pauseUp = enabled else pauseDown = enabled
        selector.wakeup()
    }

    @Synchronized
    fun outage(enabled: Boolean) {
        check(!stopped) { "Relay is closed." }
        outage = enabled
        if (enabled) disconnectAll(RelayClosure.OUTAGE)
        selector.wakeup()
    }

    @Synchronized
    fun stop() {
        if (stopped) return

        stopped = true
        disconnectAll(RelayClosure.SHUTDOWN)
        try {
            listener.close()
        } finally {
            selector.wakeup()
        }
    }

    private fun consumeSelected() {
        val keys = selector.selectedKeys().iterator()
        while (keys.hasNext()) {
            val key = keys.next()
            keys.remove()
            if (!key.isValid) continue

            if (key.channel() === listener) {
                acceptBatch()
            } else {
                val pair = key.attachment() as RelayPair
                try {
                    if (clock.now() >= pair.deadline) release(pair, RelayClosure.DEADLINE) else pair.handle(key, pauseUp, pauseDown)
                } catch (_: IOException) {
                    release(pair, RelayClosure.SOCKET_FAILURE)
                }
            }
        }
    }

    private fun prepare(): Long {
        var next = Long.MAX_VALUE
        val iterator = pairs.iterator()
        while (iterator.hasNext()) {
            val pair = iterator.next()
            val now = clock.now()
            val timedOut = now >= pair.deadline
            val due = try {
                if (timedOut) Long.MAX_VALUE else pair.prepare(now, pauseUp, pauseDown)
            } catch (_: IOException) {
                iterator.remove()
                closePair(pair, RelayClosure.SOCKET_FAILURE)
                continue
            }
            if (timedOut || pair.finished) {
                iterator.remove()
                closePair(pair, if (timedOut) RelayClosure.DEADLINE else RelayClosure.DRAINED)
            } else {
                next = minOf(next, due)
            }
        }
        if (next == Long.MAX_VALUE) return next

        return maxOf(1L, Math.ceilDiv(next - clock.now(), NANOS_PER_MILLI))
    }

    private fun acceptBatch() {
        repeat(ACCEPT_BATCH) {
            val client = listener.accept() ?: return
            if (outage || pairs.size >= config.maxConnections) {
                counts.reject()
                client.close()
            } else {
                admit(client)
            }
        }
    }

    private fun admit(client: SocketChannel) {
        val backend = try {
            SocketChannel.open()
        } catch (_: IOException) {
            counts.reject()
            client.close()
            return
        }
        val pair = RelayPair(client, backend, config, uplink, downlink, clock)
        pairs.add(pair)
        counts.admit(pairs.size)

        try {
            pair.open(selector, target)
        } catch (_: IOException) {
            release(pair, RelayClosure.SOCKET_FAILURE)
        }
    }

    private fun release(pair: RelayPair, reason: RelayClosure) {
        if (pairs.remove(pair)) closePair(pair, reason)
    }

    private fun closePair(pair: RelayPair, reason: RelayClosure) {
        counts.release(reason)
        try {
            pair.close()
        } catch (problem: IOException) {
            if (failure == null) failure = problem
        }
    }

    private fun disconnectAll(reason: RelayClosure) {
        pairs.forEach { closePair(it, reason) }
        pairs.clear()
    }

    private companion object {

        private const val ACCEPT_BATCH = 16
        private const val NANOS_PER_MILLI = 1_000_000L
    }
}
