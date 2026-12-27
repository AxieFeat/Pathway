package pathway.testkit.network

import java.net.InetSocketAddress
import java.net.StandardSocketOptions
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.SocketChannel

internal class RelayPair(
    private val client: SocketChannel,
    private val backend: SocketChannel,
    config: RelayConfig,
    up: FlowMeter,
    down: FlowMeter,
    private val clock: RelayClock,
) {

    private val uplink = StreamPipe(config, config.uplink, up)
    private val downlink = StreamPipe(config, config.downlink, down)
    private val born = clock.now()
    private val connectBy = born + config.connectTimeout.inWholeNanoseconds
    private val expireBy = born + config.maxConnectionAge.inWholeNanoseconds
    // Registration can fail after opening just one channel's selector key.
    private var clientKey: SelectionKey? = null
    private var backendKey: SelectionKey? = null

    val deadline: Long get() = if (backend.isConnected) expireBy else minOf(connectBy, expireBy)
    val finished: Boolean get() = uplink.outputEnded && downlink.outputEnded

    fun open(selector: Selector, target: InetSocketAddress) {
        client.configureBlocking(false)
        backend.configureBlocking(false)
        client.setOption(StandardSocketOptions.TCP_NODELAY, true)
        backend.setOption(StandardSocketOptions.TCP_NODELAY, true)

        clientKey = client.register(selector, 0, this)
        val connected = backend.connect(target)
        backendKey = backend.register(selector, if (connected) 0 else SelectionKey.OP_CONNECT, this)
    }

    fun prepare(now: Long, pauseUp: Boolean, pauseDown: Boolean): Long {
        if (!backend.isConnected) return deadline

        val registeredClient = checkNotNull(clientKey) { NOT_REGISTERED }
        val registeredBackend = checkNotNull(backendKey) { NOT_REGISTERED }

        uplink.shutdown(backend)
        downlink.shutdown(client)
        val upAt = uplink.due(pauseUp)
        val downAt = downlink.due(pauseDown)
        registeredClient.interestOps(interests(uplink, downAt <= now))
        registeredBackend.interestOps(interests(downlink, upAt <= now))

        var next = deadline
        if (upAt > now) next = minOf(next, upAt)
        if (downAt > now) next = minOf(next, downAt)

        return next
    }

    fun handle(key: SelectionKey, pauseUp: Boolean, pauseDown: Boolean) {
        if (key.isConnectable) {
            backend.finishConnect()
            return
        }
        if (!backend.isConnected) return

        val fromClient = key === clientKey
        val socket = if (fromClient) client else backend
        val incoming = if (fromClient) uplink else downlink
        val outgoing = if (fromClient) downlink else uplink

        if (key.isWritable) outgoing.write(socket, clock, if (fromClient) pauseDown else pauseUp)
        if (key.isReadable) incoming.read(socket, clock)
    }

    fun close() {
        uplink.discard()
        downlink.discard()
        try {
            client.close()
        } finally {
            backend.close()
        }
    }

    private fun interests(incoming: StreamPipe, writable: Boolean): Int {
        val read = if (incoming.readable) SelectionKey.OP_READ else 0
        val write = if (writable) SelectionKey.OP_WRITE else 0

        return read or write
    }

    private companion object {

        private const val NOT_REGISTERED = "The relay pair has not completed selector registration."
    }
}
