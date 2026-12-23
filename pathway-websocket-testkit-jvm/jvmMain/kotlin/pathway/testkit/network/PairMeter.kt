package pathway.testkit.network

internal class PairMeter {

    private var opened = 0L
    private var closed = 0L
    private var rejected = 0L
    private var expired = 0L
    private var peak = 0
    private var last: RelayClosure? = null

    fun admit(active: Int) {
        opened++
        peak = maxOf(peak, active)
    }

    fun reject() {
        rejected++
    }

    fun release(reason: RelayClosure) {
        closed++
        if (reason == RelayClosure.DEADLINE) expired++
        last = reason
    }

    fun snapshot(active: Int, outage: Boolean, stopped: Boolean, uplink: RelayBytes, downlink: RelayBytes): RelaySnapshot {
        return RelaySnapshot(opened, closed, rejected, expired, active, peak, outage, stopped, last, uplink, downlink)
    }
}
