# Isolate loopback-only transport profile verification

Register a dedicated JVM verification module. Its main code has no network-library dependency; only tests consume the real socket adapter. The ordinary JVM convention builds a local JAR, but the publishing convention is deliberately absent. Network profile helpers must never enter a product runtime or portable API by transitive dependency.

The fixture's intended use is a locally owned loopback server and client. Both listener and destination must be loopback; a caller must not relay toward arbitrary hosts. Bound bytes, connections, lifetime and work, attribute measured delay/throughput and cancellation clearly, and never describe loopback backpressure as a measured public network or operating-system packet loss. No test result or throughput outcome is claimed by this setup commit.
