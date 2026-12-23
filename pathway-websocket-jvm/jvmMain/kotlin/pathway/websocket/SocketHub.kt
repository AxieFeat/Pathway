package pathway.websocket

import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import pathway.session.SessionGroup

internal class SocketHub(val options: SocketOptions) : AutoCloseable {

    private val group = SessionGroup.create(options.maxConnections, options.maxBytes, options.maxMessages)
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

    init {
        timer.removeOnCancelPolicy = true
    }

    @Synchronized
    fun reserve(isInbound: Boolean): JettyPeer? {
        // Keep a platform slot until the socket really closes, even if its application queues have already been released.
        if (isClosed || peers.size >= options.maxConnections) return null

        val core = group.tryOpen(options.session) ?: return null
        val peer = JettyPeer(this, core, isInbound)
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
    fun forget(peer: JettyPeer) {
        peers.remove(peer)
        unclaimed.remove(peer)
        if (peers.isEmpty()) {
            deadlines?.cancel(false)
            deadlines = null
        }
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
