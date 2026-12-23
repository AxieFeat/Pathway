# Bound and observe a local TCP stream

## Change

- Added a test-only loopback relay with independent shapes for each direction of each admitted pair. A single nonblocking selector owns the sockets; there is no queued callback or timer per chunk.
- Preallocated a fixed ring on both sides. A full ring removes read interest. Short reads consume slots as well as bytes. The configurable upper bound is two directions times the connection cap times the ring size, with a separate 16 MiB ceiling on aggregate payload storage.
- Delayed windows become eligible independently rather than paying a full propagation delay serially for every chunk. A deterministic phase cycle follows stream byte offsets even when the OS splits a read. Successful writes advance a rate clock; a stopped reader cannot accumulate an unlimited future burst.
- Made pause, whole-pair outage and permanent shutdown separate controls. FIN follows the queued bytes in its direction without taking away the reverse stream. The absolute pair lifetime also covers paused and half-open links. A held socket cannot reserve a pair forever.
- Added atomic byte/slot and connection totals. Every consumed byte is written, queued or abandoned with the entire pair. The final closure reason distinguishes two cleanly drained half-closes from a socket failure, deadline or operator action.

## Why

A TCP impairment fixture must not remove bytes inside a live stream to imitate packet loss: the actual TCP stack retransmits segments and preserves stream order. The relay therefore forwards the original bytes, including any TLS handshake, and uses explicit socket termination for outages. It cannot observe IP retransmission or delivery to the application. Loopback-only bind/target validation and test-only packaging keep this out of production transport.

## Verification

- Raw socket controls cover bounded one-way pause with an independently live reverse path, exact binary content followed by FIN in both directions, cap exhaustion across two connections, rejection during an outage, fresh admissions after reopening, hard lifetime and idempotent shutdown.
- The timer controls compare one-way delays against real elapsed time and transfer multiple windows without serially multiplying the configured latency. Separate throughput gates use the bound `(bytes - chunkBytes) / rate` with integer-clock rounding and explicit test deadlines.
- Deterministic controls cover the four delay phases, ceiling division for a fractional byte interval, invalid memory/time parameters, and rejection of unresolved, non-loopback, wildcard and zero-port destinations before opening a listener.
- These are bounded socket and byte-ring tests. They do not measure total process or kernel memory, exact WAN goodput, packet loss, or a production service.
