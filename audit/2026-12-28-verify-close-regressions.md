# 2026-12-28 — Pin Pathway close regression identities

Verification-only child of 5b1db300a56a097101f13b2f46f88e7b04af6e1b on Axie.
The candidate parent is 28de85c6c9bab3a9a9b063ba29b7fd7b2b45572f and its grandparent is
398324f87c4edcc50e6a23b2e8fffeef8b9790fc. The latter adds only a qualification audit
to the historically tested 526e31bf83858cb80bd6d509eb52637cee9f05ce.

## Why this separate gate exists

A successful filtered Gradle invocation does not establish that the previous tests ran.
The original 151 result identities come from the SHA-256 pinned historical qualification.json
(cfcd34e21de324f923615b8cf3ba04d3ada6553344603f7b509e821ed0029b29).
The candidate changes no prior tests, test tasks, conventions, dependencies or CI filters.
No Ignore, Disabled, assumption skip or task suppression was found in the candidate changes.
The only additions to the test inventory are these four pathway.websocket methods.

- DisconnectFailureTest.reentrantAbortRetainsTheSlotAndFirstOriginUntilDisconnectThrows
- DisconnectFailureTest.hubCloseContinuesAfterTheFirstDisconnectFails
- DisconnectFailureTest.lateOpenAfterCancellationDoesNotRetireTheReplacement
- CloseAcknowledgementTest.abnormalCloseReleasesAdmissionEvenWhenAcknowledgementThrows

These call the registered peer and hub with controlled engine boundaries. They cannot establish
a live Jetty failure or TLS handshake. Preserve independent socket coverage including:

- LoopbackTransportTest.fullDuplexMessagesAreDetachedAndEmptyIsNotEndOfStream
- LoopbackTransportTest.localCancelAndFailedHandshakeRefundSlotsBeforeReconnect
- LoopbackTransportTest.cancellingOneOfTwoLinksToTheSameOriginPreservesTheOther
- LoopbackTransportTest.fullSharedLedgerRejectsAnOutgoingOfferWithoutTakingItsPayload
- TrackedSecureWriterTest.trackedPlaintextDoesNotAttestTlsAndLocalCancellationHasDistinctProvenance
- TrackedSecureWriterTest.actualAbnormalLoopbackLossAllowsFreshTypedAcquisitionWithoutOldPeerReplay
- TrackedSecureWriterTest.deliveredSecureMessageWithHeldCompletionRetainsCreditAcrossDeadlineAndIndependentPeerProgress
- VerifiedTlsTest.wssAcceptsTheTrustedMatchingCertificateAndRejectsOtherTrustOrNames
- reconnect.PendingSecureReconnectTest.cancelDuringARealPendingTlsConnectClosesTheSocketWithoutAnotherAttempt
- reconnect.ReconnectLoopbackTest.refusedDialThenRestartedWssReturnsAFreshPeerWithoutReplayingOldBytes
- reconnect.ReconnectLoopbackTest.untrustedIdentityAndRejectedRouteAreNotRetried

The source-only CLI enumerates the entire inventory, including relay testkit methods.
The README gives full and diagnostic commands. The gate rejects changes to candidate HEAD,
dirty tracked or nonignored inputs, unexpected Kotlin test files, mismatched source identities,
missing or extra suite files, stale XML, wrong target decorations, incorrect method multisets,
nonzero counters and skipped or failed child elements. It only reads existing reports.
A trusted runner must retain process status and logs. File times alone cannot attest execution.

## Historical Maven evidence and limits

Rehashed the prior receipt and matched all 44 recorded physical SHA-256 values under the
dedicated maven-layout/pathway/messaging repository. Historical version 0.1.0-layout-SNAPSHOT
covers pathway-session and pathway-testkit (root, -jvm and -wasm-js each), plus pathway-websocket-jvm.
The network testkit is unpublished. The old receipt records ten role graph rows and three cases:
roundTripThroughPublishedSessionAndTestkit on JVM and Wasm/Node, and
publicJvmAdapterIsAvailableWithoutStartingNetwork on JVM. These are historical facts only.
Keep these files isolated. For any new publication use a new dedicated repository and version,
run verification/project-layout/verify_local_publications.py with explicit --repository and
--version, and independently repeat the foreign consumer graph, case and before/after hash checks.

## Checks performed

Source mode passed on the exact candidate (44 + 44 + 3 + 3 + 47 + 14 = 155).
The XML reader matched the historical 43 real suites and 151 cases against the historical set.
The same files failed against the candidate at pathway-websocket-jvm/test as required.
Three parser unit tests passed, including method substitution, omission, duplication, extra rows,
wrong class and nonpassing child nodes under false zero counters. These controls are not QA receipts.
No Gradle, JVM, Wasm, transport, publication or network execution. The fresh candidate still
requires 45 suites, all 155 results, a successful full build and separate publication qualification.
