# Exercise tracked delivery boundaries

## Tests added

- Bound byte and empty-write admission before detachment and verify exact credit retirement, duplicate callback identity and endpoint stop.
- Establish two independent verified TLS peers, deliver a known binary message to the remote application, then hold only delivery of its real native completion callback. Retain the detached reservation, reject a second write on that peer and observe another peer's own message and local completion.
- Advance an atomic test clock to the original 200 ms deadline, require the original ticket to expire with local-deadline provenance, and retain detached credit until the held callback is delivered. Do not equate delayed callback observation with native queue occupancy. Check actual plaintext setup is not attested TLS and local cancellation remains distinguishable.
- Verify typed reconnect refuses local, unknown and protocol outcomes without dialing; confirm eligible observed remote/transport outcomes allow an independent acquisition. Force actual remote socket loss on a loopback connection and require a fresh peer through the typed controller; never retry the retired peer.

The deadline in the held-callback test is deterministic local policy time. The actual TLS connection, payload delivery and native callback are real, but this test does not measure real-time delivery latency, WAN throughput, or remote processing speed. Existing and independent staged secure echo tests remain distinct.

The new coverage is committed before the authorized local build slot. Source preflight is not a test execution or publication claim.
