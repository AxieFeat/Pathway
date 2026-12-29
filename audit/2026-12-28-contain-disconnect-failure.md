# 2026-12-28 — Contain Jetty disconnect failures after terminal selection

Base: Pathway 398324f87c4edcc50e6a23b2e8fffeef8b9790fc on Axie.
Scope: JVM WebSocket adapter, local cancellation and rejected late opens.

## Failure and contract

SocketPeer.cancel releases portable leases immediately and keeps admission through the first disconnect call.
At the base, JettyPeer.finish (168–192) selects a terminal result before invoking Session.disconnect.
Its finally retires the current slot and completes the future, but a RuntimeException still leaves cancel.
SocketHub.close (141–150) sets isClosed before iterating peers. The first such exception interrupts that
iteration and a second close returns early. It can also skip engine.stop in JettyClient:70–71 and JettyServer:41–42.
JettyPeer:101 has a second unguarded disconnect when an open arrives after cancellation.

## Change and boundaries

Contain RuntimeException only around the two terminal disconnect calls. Do not retry, log engine details,
catch Error or wrap the hub loop. Handling only hub shutdown would miss direct cancellation, failed I/O,
handshake cleanup, deadline aborts and rejected opens. No protocol frame or public API changes.

Under the hub monitor, the first finish marks isDone, preserves the first origin and local code, clears
assembly and portable state, removes pending admission and detaches the socket. Reentrant finish returns.
The abort runs outside the monitor. The existing finally still forgets the peer before completing the future
outside the monitor, even for an Error. A rejected late open owns no new slot and cannot finish the peer again.
Normal engine close still uses finish without abort. A protocol CloseException still lets Jetty send its frame.
TrackedPeerState.terminate keeps detached native credit until the matching callback, discarded pre-submit action
or engine stop. Local completion does not attest physical network teardown.

## Evidence

- Read the socket contract, client and server shutdown paths, hub scheduling, read and write callbacks,
  tracked credit retirement and reconnect cancellation. One direct disconnect call remains in the scoped helper.
- Added DisconnectFailureTest with a throwing Session proxy for reentrant cancellation, two-peer shutdown
  and a stale open after slot reuse. The tests exercise local behavior without real connections.
- Passed python -B verification/preflight.py (131 tracked Kotlin sources, layout and both negative controls)
  and git diff --cached --check. No generated publication or dependency changes.
- Source-only task. No Gradle, JVM or live Jetty execution. Next run the JVM adapter tests including
  DisconnectFailureTest, DisconnectAdmissionTest and CloseProvenanceTest before qualifying a new artifact.
