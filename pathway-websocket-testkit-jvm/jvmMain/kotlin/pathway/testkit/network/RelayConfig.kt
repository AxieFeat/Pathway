package pathway.testkit.network

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Explicit bounds for a local, nonproduction TCP fixture. A direction owns a fixed ring; when full, socket reads stop.
 * Each admitted connection owns two rings. Kernel socket buffers, TLS and application buffers are separate.
 *
 * @param uplink Client-to-backend shape.
 * @param downlink Backend-to-client shape.
 * @param maxConnections Simultaneous admitted pairs, including unfinished upstream connects.
 * @param chunkBytes Maximum single read or write, also the width of one logical jitter window.
 * @param slotsPerDirection Preallocated chunks per direction and connection.
 * @param connectTimeout Deadline for the connection from the relay to its local backend.
 * @param maxConnectionAge Hard lifetime from admission; a paused or half-open connection cannot survive this bound.
 *
 * @throws IllegalArgumentException If an admission, queue or timing bound exceeds the fixture limits.
 */
public data class RelayConfig @Throws(IllegalArgumentException::class) constructor(
    /**
     * Shape for client-to-backend bytes.
     */
    public val uplink: RelayShape = RelayShape(),
    /**
     * Shape for backend-to-client bytes.
     */
    public val downlink: RelayShape = RelayShape(),
    /**
     * Maximum live pairs including in-flight upstream connects.
     */
    public val maxConnections: Int = 2,
    /**
     * Maximum bytes in one read, write or logical variation window.
     */
    public val chunkBytes: Int = 2_048,
    /**
     * Number of fixed-size chunks in each ring.
     */
    public val slotsPerDirection: Int = 32,
    /**
     * Limit for the nonblocking upstream connect.
     */
    public val connectTimeout: Duration = 3.seconds,
    /**
     * Absolute lifetime of an admitted pair, including pauses and half-closes.
     */
    public val maxConnectionAge: Duration = 15.minutes,
) {

    /**
     * Maximum memory in payload rings for all directions and all admitted connections; excludes metadata and operating-system buffers.
     */
    public val payloadCapacity: Int

    init {
        require(maxConnections in 1..MAX_PAIRS) { "Invalid connection limit." }
        require(chunkBytes in 1..MAX_CHUNK && slotsPerDirection in 1..MAX_SLOTS) { "Invalid payload ring." }
        require(connectTimeout in 1.milliseconds..30.seconds && maxConnectionAge in 1.milliseconds..24.hours) { "Invalid socket deadline." }

        val bytes = maxConnections.toLong() * 2 * chunkBytes * slotsPerDirection
        require(bytes <= MAX_PAYLOAD_BYTES) { "Total payload ring capacity exceeds the fixture budget." }
        payloadCapacity = bytes.toInt()
    }

    private companion object {

        private const val MAX_PAIRS = 16
        private const val MAX_CHUNK = 16_384
        private const val MAX_SLOTS = 128
        private const val MAX_PAYLOAD_BYTES = 16_777_216L
    }
}
