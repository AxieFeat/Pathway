package pathway.websocket

/**
 * Endpoint-local reservations and actual detached data-frame staging still awaiting exact callback retirement.
 * This is not a measurement of engine, TLS, kernel or remote acknowledgement state.
 *
 * @property reservedBytes Accepted payload credit, including pre-detach writes.
 * @property reservedWrites Accepted write slots, including zero-byte payloads.
 * @property detachedBytes Payload copies issued toward the engine and not yet retired.
 * @property detachedWrites Detached write count, including zero-byte payloads.
 */
public data class TrackedWriterUsage(
    public val reservedBytes: Long, public val reservedWrites: Int, public val detachedBytes: Long, public val detachedWrites: Int,
)
