package pathway.testkit.network

/**
 * Atomic fixture observation, also available after shutdown.
 *
 * @param opened Admitted socket pairs, including attempts to connect the backend.
 * @param closed Admitted pairs released for any reason.
 * @param rejected Inbound TCP sockets immediately closed because of an outage or admission limit.
 * @param expired Admitted pairs closed by their connection or lifetime deadline; included in [closed].
 * @param active Current admitted pairs.
 * @param peakActive Highest simultaneous admitted pair count.
 * @param outage Whether new sockets are currently refused by the established outage control.
 * @param stopped Whether the relay has permanently stopped.
 * @param lastClosure Last admitted pair closure, or null until one ends.
 * @param uplink Totals for the client-to-backend direction.
 * @param downlink Totals for the backend-to-client direction.
 */
public data class RelaySnapshot(
    /**
     * Admitted pairs over the lifetime of the relay.
     */
    public val opened: Long,
    /**
     * Released admitted pairs.
     */
    public val closed: Long,
    /**
     * Inbound sockets immediately rejected during outage or at capacity.
     */
    public val rejected: Long,
    /**
     * Pairs released at their connect or lifetime deadline.
     */
    public val expired: Long,
    /**
     * Pairs currently consuming capacity.
     */
    public val active: Int,
    /**
     * Maximum simultaneous admitted pairs.
     */
    public val peakActive: Int,
    /**
     * Whether already accepted and new arrivals are subject to a whole-link outage.
     */
    public val outage: Boolean,
    /**
     * Whether the fixture has permanently shut down.
     */
    public val stopped: Boolean,
    /**
     * Most recently observed pair closure reason.
     */
    public val lastClosure: RelayClosure?,
    /**
     * Aggregated client-to-backend stream counters.
     */
    public val uplink: RelayBytes,
    /**
     * Aggregated backend-to-client stream counters.
     */
    public val downlink: RelayBytes,
)
