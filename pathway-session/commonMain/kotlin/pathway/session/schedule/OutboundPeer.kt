package pathway.session.schedule

/**
 * Owner-confined peer handle, never a socket. Only the scheduler owner may call its methods.
 */
public interface OutboundPeer<T : Any> {

    /**
     * Unique nonreused identity within this scheduler lifetime.
     */
    public val id: Long

    /**
     * First terminal cause, otherwise null.
     */
    public val stopReason: ScheduleStop?

    /**
     * Current local reservation and retirement counters.
     */
    public val usage: ScheduleUsage

    /**
     * Admits a caller-immutable unstamped value and a conservative upper bound for its complete encoded message.
     * The value's referenced object graph is caller-controlled, not measured by this byte accounting.
     * A key is optional for replaceable traffic and forbidden for all other classes. Replacement retires only an
     * unclaimed pending value; it cannot change the active writer's selection or its deadline.
     *
     * @param traffic Explicit local classification, not a wire flag.
     * @param value Immutable caller-supplied intent.
     * @param reservedBytes Conservative complete wire size including any later header.
     * @param replaceKey Optional opaque coalescing key scoped to this peer.
     * @return Immediate local admission decision.
     */
    public fun offer(traffic: TrafficClass, value: T, reservedBytes: Int, replaceKey: Long? = null): ScheduleOffer

    /**
     * Immediately terminates this peer's arbitration, revoking all pending and held values without replay.
     */
    public fun cancel()
}
