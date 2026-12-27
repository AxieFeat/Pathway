package pathway.websocket.jetty

import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import pathway.session.SessionGroup
import pathway.websocket.SocketOptions
import pathway.websocket.SocketPeer
import pathway.websocket.SocketUsage
import pathway.websocket.TrackedWriteLimits
import pathway.websocket.TrackedWriterUsage

internal class SocketHub(
    val options: SocketOptions,
    trackedLimits: TrackedWriteLimits? = null,
    val writer: NativeBinaryWriter = NativeBinaryWriter.DIRECT,
) : AutoCloseable {

    private val group = SessionGroup.create(options.maxConnections, options.maxBytes, options.maxMessages)
    private val writers = trackedLimits?.let(::NativeWriteLedger)
    val isTracked: Boolean get() = writers != null
    private val peers = LinkedHashSet<JettyPeer>()
    private val unclaimed = LinkedHashSet<JettyPeer>()
    private val timer = ScheduledThreadPoolExecutor(1) { task ->
        Thread(task, TIMER_NAME).also { thread -> thread.isDaemon = true }
    }
    private var deadlines: ScheduledFuture<*>? = null
    private var assemblyBytes = 0L
    private var isClosed = false
    private var isWakeQueued = false

    val usage: SocketUsage
        get() = synchronized(this) { SocketUsage(peers.size, group.retainedBytes, group.retainedMessages, assemblyBytes) }

    val writerUsage: TrackedWriterUsage
        get() = synchronized(this) { writers?.usage ?: TrackedWriterUsage(0L, 0, 0L, 0) }

    init {
        require(trackedLimits == null || trackedLimits.maxDetachedBytes >= options.session.messageBytes) {
            "Tracked writer credit must fit one maximum-size message."
        }
        timer.removeOnCancelPolicy = true
    }

    @Synchronized
    fun reserve(isInbound: Boolean, secureExpected: Boolean = false): JettyPeer? {
        // Keep platform admission through the disconnect invocation or terminal close, independently of application queues.
        if (isClosed || peers.size >= options.maxConnections) return null

        val core = group.tryOpen(options.session) ?: return null
        val peer = if (isTracked) {
            TrackedJettyPeer(this, core, isInbound, secureExpected)
        } else {
            JettyPeer(this, core, isInbound, secureExpected)
        }
        peers.add(peer)
        if (deadlines == null) {
            deadlines = timer.scheduleWithFixedDelay(::drive, TICK_MILLIS, TICK_MILLIS, TimeUnit.MILLISECONDS)
        }

        return peer
    }

    @Synchronized
    fun pollAccepted(): SocketPeer? {
        val iterator = unclaimed.iterator()
        if (!iterator.hasNext()) return null

        val peer = iterator.next()
        iterator.remove()

        return peer
    }

    @Synchronized
    fun admit(peer: JettyPeer) {
        if (!isClosed && peer in peers) unclaimed.add(peer)
    }

    @Synchronized
    fun beginClosing(peer: JettyPeer) {
        // Stop publishing the peer immediately; its closing platform slot still belongs to this hub.
        unclaimed.remove(peer)
    }

    @Synchronized
    fun forget(peer: JettyPeer) {
        peers.remove(peer)
        unclaimed.remove(peer)
        if (peers.isEmpty()) {
            deadlines?.cancel(false)
            deadlines = null
        }
    }

    fun reserveWriter(bytes: Int): NativeWriteLedger.Credit? = writers?.reserve(bytes)

    fun detachWriter(credit: NativeWriteLedger.Credit) {
        checkNotNull(writers).detach(credit)
    }

    fun releaseWriter(credit: NativeWriteLedger.Credit) {
        checkNotNull(writers).release(credit)
    }

    @Synchronized
    fun writerEngineStopped() {
        check(isClosed)
        writers?.stopped()
    }

    fun canReceive(amount: Int, bytes: Int, messages: Int): Boolean {
        // Called only inside the same short owner section as the actual admission.
        return bytes <= options.session.inboundBytes - amount && messages < options.session.messagesPerDirection &&
                group.retainedBytes <= options.maxBytes - amount && group.retainedMessages < options.maxMessages
    }

    fun reserveAssembly(amount: Int): Boolean {
        if (amount > options.maxBytes - assemblyBytes) return false
        assemblyBytes += amount

        return true
    }

    fun releaseAssembly(amount: Int) {
        assemblyBytes -= amount
    }

    @Synchronized
    fun wake() {
        if (isClosed || isWakeQueued || peers.isEmpty()) return
        isWakeQueued = true

        // Coalesce all producer and I/O signals: the executor never accumulates a task per message.
        timer.execute {
            synchronized(this) { isWakeQueued = false }
            drive()
        }
    }

    override fun close() {
        val current = synchronized(this) {
            if (isClosed) return
            isClosed = true
            peers.toList()
        }

        timer.shutdownNow()
        current.forEach(JettyPeer::cancel)
    }

    private fun drive() {
        val current = synchronized(this) { peers.toList() }
        current.forEach(JettyPeer::drive)
    }

    private companion object {

        private const val TICK_MILLIS = 5L
        private const val TIMER_NAME = "pathway-websocket-deadlines"
    }
}
