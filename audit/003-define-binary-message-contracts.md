# Define bounds and borrowed binary message contracts

Added portable session limits and explicit lifecycle, delivery, admission and local write outcomes. A complete message defaults to at most 65,536 bytes; retained inbound and outbound application bytes default to 131,072 and 262,144 per connection. Each direction also has a count limit: a stream of valid empty binary messages must still consume capacity. Residence and close deadlines cannot be zero or infinite.

A borrowed value has no mutable backing-array accessor. Callers can read a byte, detach an owned copy, or copy into their own existing storage. The next increment supplies a concrete owner and verifies revocation. Ordered reliable delivery is a property of the established stream, not a remote receipt or an instruction to replay after reconnect.

Added configuration tests for exact defaults and invalid bounds. The build-input preflight also checks the tracked sources' portable imports and structural limits. No platform socket, buffer pool or throughput claim is introduced.
