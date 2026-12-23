package pathway.testkit.network

/**
 * Reason an admitted pair was finally released; this classifies socket lifecycle, not application acknowledgments.
 */
public enum class RelayClosure {

    /**
     * Both inputs ended and every queued byte was forwarded before both output half-closes.
     */
    DRAINED,

    /**
     * A socket operation failed, including a peer reset, a refused backend or a write to an already-closed endpoint.
     */
    SOCKET_FAILURE,

    /**
     * The connect or absolute lifetime deadline expired.
     */
    DEADLINE,

    /**
     * An explicit outage stopped the whole pair.
     */
    OUTAGE,

    /**
     * The fixture owner closed the relay.
     */
    SHUTDOWN,
}
