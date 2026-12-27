package pathway.websocket.jetty

import pathway.websocket.TrackedWriteLimits
import pathway.websocket.TrackedWriterUsage

internal class NativeWriteLedger(private val limits: TrackedWriteLimits) {

    private val credits = mutableSetOf<Credit>()
    private var reservedBytes = 0L
    private var detachedBytes = 0L
    private var detachedWrites = 0

    val usage: TrackedWriterUsage
        get() = TrackedWriterUsage(reservedBytes, credits.size, detachedBytes, detachedWrites)

    fun reserve(bytes: Int): Credit? {
        if (credits.size >= limits.maxDetachedWrites || bytes > limits.maxDetachedBytes - reservedBytes) return null
        val credit = Credit(bytes)
        credits.add(credit)
        reservedBytes += bytes

        return credit
    }

    fun detach(credit: Credit) {
        check(credit in credits && !credit.detached)
        credit.detached = true
        detachedBytes += credit.bytes
        detachedWrites++
    }

    fun release(credit: Credit) {
        if (!credits.remove(credit)) return
        reservedBytes -= credit.bytes
        if (credit.detached) {
            detachedBytes -= credit.bytes
            detachedWrites--
        }
    }

    // Only the terminal stopped endpoint discards unresolved reservations. No endpoint can admit further peers afterwards.
    fun stopped() {
        credits.clear()
        reservedBytes = 0L
        detachedBytes = 0L
        detachedWrites = 0
    }

    internal class Credit(val bytes: Int) {

        var detached = false
    }
}
