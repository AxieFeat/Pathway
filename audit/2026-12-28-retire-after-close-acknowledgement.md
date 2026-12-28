# 2026-12-28 — Retire a peer after a failed close acknowledgement

Axie, source-only review. Local origin/master 398324f87c4edcc50e6a23b2e8fffeef8b9790fc
is the parent of 28de85c6c9bab3a9a9b063ba29b7fd7b2b45572f. This change builds on the latter.
The local reference was read without contacting a remote or inspecting a published binary.

## Findings in priority order

1. Both reviewed revisions call callback.succeed() before finish in JettyPeer.kt:121–126.
   On an engine-only abnormal close there need not be a preceding wire CLOSE frame.
   If acknowledgement throws, the listener skips retirement. An open idle peer with an
   outstanding demand and no traffic or close deadline then has no forced next transition
   in PeerState.next. It can remain admitted and even unclaimed. Keep acknowledgement
   first and put the existing non-abort finish in finally. The callback exception remains
   visible. No new disconnect, retry, error logging, status mapping or policy change.
2. On the older revision a failing disconnect escapes after retirement and interrupts
   SocketHub.close:141–150. The reviewed child contains only RuntimeException at the native
   disconnect boundary, including the late-open case. DisconnectFailureTest invokes actual
   hub.reserve, registered JettyPeer.cancel and hub.close. The proxy throws at Session.disconnect,
   not at cancel. On the old source that exception escapes the first caller and the two-peer
   loop stops before the second attempt. On the child the test requires both attempts and
   zero usage. Its reentrant error callback runs before the injected throw. This is a source
   counterexample, not evidence that a specific Jetty release has thrown in production.
3. No second ownership defect identified in the bounded queues. SocketHub.reserve checks
   peers.size independently of released group leases. beginClosing removes publication.
   The first finish under the hub monitor sets isDone, releases assembly and portable leases,
   detaches the socket and records detail. Reentrant or concurrent finish cannot repeat it.
   Disconnect runs outside that monitor. forget precedes future completion outside the lock.
   A concurrent close can return from an already claimed cancel before its first disconnect
   returns. Observe termination for completion. An inline blocking continuation can delay
   later peers, as documented by SocketPeer. There is no new wait in this patch.
   BinaryAssembler reserves one message limit per partial message against its own budget.
   TrackedPeerState.terminate keeps detached credits charged. NativeWriteLedger.release
   removes by credit identity, so a late callback cannot refund a replacement reservation.
   Exhaustion can block further writes until exact callback or confirmed engine stop.
   Releasing credit on disconnect alone would undercount native ownership.

## Coverage and limits

JettyClient.kt:29–32 and JettyServer.kt:64–72 select the same hub and peer for WS and WSS.
Secure attestation reads Session.isSecure during open. Neither change alters TLS or endpoints.
Engine stop and pending HTTP upgrade handling are separate from peer acknowledgement.
No blanket endpoint exception suppression was introduced. Jetty remains an implementation
dependency of pathway-websocket-jvm. Source inspection found no Jetty imports outside the
jetty implementation package in jvmMain. No common, facade or build changes. No ABI claim.

CloseAcknowledgementTest uses a registered tracked peer, a Session proxy reporting secure
transport and an injected failing success callback. It checks the original exception, callback
order, monitor boundaries, abnormal provenance, removal from the accept queue and slot reuse.
On the old source the unclaimed peer remains observable immediately after the throw.
The secure flag exercises adapter selection only. No TLS handshake occurs in this fixture.

Passed python -B verification/preflight.py (132 tracked Kotlin sources, layout and negative
controls) and git diff --cached --check. No JVM, Gradle, network or live engine execution.
The JVM convention maps jvmTest sources to the test task. Suggested local QA on Windows:

    .\gradlew.bat :pathway-websocket-jvm:test --tests pathway.websocket.CloseAcknowledgementTest --tests pathway.websocket.DisconnectFailureTest --tests pathway.websocket.DisconnectAdmissionTest --tests pathway.websocket.EngineCallbackProvenanceTest

Follow with the full module test task including VerifiedTlsTest, LoopbackTransportTest,
TrackedSecureWriterTest and FragmentBudgetTest when transport execution is authorized.
