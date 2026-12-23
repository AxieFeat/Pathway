package pathway.testkit.network

import java.nio.ByteBuffer
import java.nio.channels.SocketChannel

internal class StreamPipe(config: RelayConfig, private val shape: RelayShape, private val meter: FlowMeter) {

    private val width = config.chunkBytes
    private val chunks = Array(config.slotsPerDirection) { ByteBuffer.allocate(width) }
    private val releaseAt = LongArray(chunks.size)
    private var head = 0
    private var size = 0
    private var queued = 0
    private var received = 0L
    private var nextWrite = 0L

    var inputEnded = false
        private set
    var outputEnded = false
        private set

    val readable: Boolean get() = !inputEnded && size < chunks.size
    val needsShutdown: Boolean get() = inputEnded && size == 0 && !outputEnded

    fun due(paused: Boolean): Long {
        if (paused || size == 0) return Long.MAX_VALUE

        return maxOf(nextWrite, releaseAt[head])
    }

    fun read(source: SocketChannel, clock: RelayClock) {
        if (!readable) return

        val tail = (head + size) % chunks.size
        val chunk = chunks[tail]
        chunk.clear()
        chunk.limit(width - (received % width).toInt())
        val count = source.read(chunk)

        if (count < 0) {
            inputEnded = true
            return
        }
        if (count == 0) return

        releaseAt[tail] = clock.now() + shape.delayAt(received / width)
        chunk.flip()
        received += count
        queued += count
        size++
        meter.receive(count)
    }

    fun write(destination: SocketChannel, clock: RelayClock, paused: Boolean) {
        if (due(paused) > clock.now()) return

        val chunk = chunks[head]
        val count = destination.write(chunk)
        if (count == 0) return

        queued -= count
        meter.forward(count, !chunk.hasRemaining())
        nextWrite = clock.now() + shape.spacingAfter(count)

        if (!chunk.hasRemaining()) {
            head = (head + 1) % chunks.size
            size--
        }
    }

    fun shutdown(destination: SocketChannel) {
        if (!needsShutdown) return

        destination.shutdownOutput()
        outputEnded = true
    }

    fun discard() {
        meter.discard(queued, size)
        queued = 0
        size = 0
    }
}
