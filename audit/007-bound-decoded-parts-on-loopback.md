# Bound decoded binary parts on loopback

Added real loopback fixtures which send ordinary binary frames through the JDK WebSocket client. A 64-byte test limit makes aggregation and single-slot pressure observable without generating a load test. Two parts totaling exactly 64 bytes arrive as one message; 65 bytes close both ends with 1009. A text message closes with 1003. An ordinary HTTP GET without an upgrade fails with a 4xx response and no application peer. Twelve single-byte messages reach a deliberately slow consumer in FIFO order while its application queue retains at most one message.

An initial assertion on the part limit failed: Jetty's partial-message callback omits empty nonfinal frames. Counting that callback therefore did not count every part. The adapter now consumes the engine's decoded frame callbacks, including empty nonfinal parts; it does not reimplement the WebSocket parser. The retained regression expects 1008 at the configured part limit. A second 1008 test observes the assembly deadline from the first part. A two-client test reserves all fragment scratch with one partial message, sees 1013 on the other client and verifies that finishing the first assembly refunds the reservation. A separate test checks a matching PONG followed by an intact 65,536-byte binary message.

The tests exercise the defined application, assembly and transport counters. They do not measure total process memory or bandwidth, validate all frame formats, or claim throughput under contention.

The client applies destination policy to the caller's URI, not an HTTP redirect target. A 307 from a test HTTP listener terminates the upgrade without visiting the second local route. No external host is contacted by this test.
