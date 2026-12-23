package pathway.testkit.network

internal class FlowMeter {

    private var read = 0L
    private var written = 0L
    private var queued = 0L
    private var peak = 0L
    private var slots = 0
    private var peakSlots = 0
    private var abandoned = 0L

    fun receive(bytes: Int) {
        read += bytes
        queued += bytes
        peak = maxOf(peak, queued)
        slots++
        peakSlots = maxOf(peakSlots, slots)
    }

    fun forward(bytes: Int, released: Boolean) {
        if (released) slots--
        written += bytes
        queued -= bytes
    }

    fun discard(bytes: Int, released: Int) {
        slots -= released
        abandoned += bytes
        queued -= bytes
    }

    fun snapshot(): RelayBytes = RelayBytes(read, written, queued, peak, slots, peakSlots, abandoned)
}
