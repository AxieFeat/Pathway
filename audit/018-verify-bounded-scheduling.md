# Verify the bounded scheduling candidate

## Qualified source and local stage

- Producer commit: `4ceaffcb252ea548d04f8b12c549a2f5952381ee`
- Producer tree: `7278a68bd49c2c2955a666f683c3527734facee5`
- Local Maven version: `pathway.messaging:*:0.1.0-w8.4ceaffc`
- Actual environment: Windows x64, Eclipse Temurin 25.0.5.1+2, Gradle 9.9.4, at most two workers, offline dependency and npm resolution.

This audit is a documentation-only descendant. It does not change the qualified producer tree or relabel the artifacts.

## Actual verification

The first configured source-policy run at `3b2b424970bab29b1ad4b5be56f380e709c3e1ad` correctly rejected outdated generic KDoc.
The documentation fix at the qualified producer commit passed the unchanged configured Detekt gate: positive control exit 0,
negative control exit 2, all 124 repository Kotlin files exit 0. No suppression or rule weakening was introduced.

The complete `check` run succeeded in 51 seconds with 59 executed tasks. Actual XML results:

| Suite | Tests |
| --- | ---: |
| `pathway-session:jvmTest` | 44 |
| `pathway-session:wasmJsNodeTest` | 44 |
| `pathway-testkit:jvmTest` | 3 |
| `pathway-testkit:wasmJsNodeTest` | 3 |
| `pathway-websocket-jvm:test` | 33 |
| `pathway-websocket-testkit-jvm:test` | 13 |
| **Total** | **140** |

There were 38 XML suites and zero failures, errors or skips. The tracked Wasm package lock did not change.
The new portable admission/fairness/lifetime tests ran as 15 named cases on each of JVM and Wasm; all seven new JVM
tracked-delivery, ledger and typed-termination cases passed. Exact XML SHA-256 digests:

| Suite | Target | Tests | SHA-256 |
| --- | --- | ---: | --- |
| ScheduleAdmissionTest | JVM | 4 | `509fac1b953a8b1136a311808df247e46723d4beb8bf9c0320449811d5d4f5d5` |
| ScheduleFairnessTest | JVM | 6 | `4e33d058c0d945bedddc523b59ec2c13251e005bb6c4ce8145cc21b0282a01da` |
| ScheduleLifetimeTest | JVM | 5 | `ddba8c74a3f1fd42af70c40465b6075a2d45196f3f2dae6664b298b36a85003c` |
| ScheduleAdmissionTest | Wasm/Node | 4 | `3669f0f963c98479a111754ae93bae86c42ff0efb4871ff529fc0afb4acbc8d6` |
| ScheduleFairnessTest | Wasm/Node | 6 | `2a53b7d190a09420677af1e80815648a9c0c2f67982ed4befeffbc8d4cc11138` |
| ScheduleLifetimeTest | Wasm/Node | 5 | `3529d8a455cdd07e5dafc2c224c4770faaab1272e750653250ce556d497c0cd6` |
| NativeWriteLedgerTest | JVM | 3 | `b245adcc4084c12808a65c0e56480328a142c260e052bf62111bf999c3e10664` |
| TypedTerminationTest | JVM | 1 | `f26ebd1c40e62131e507f08e501414e112ec40ce00735475ab37a5bc70b74240` |
| TrackedSecureWriterTest | JVM | 3 | `a6fa21c5db01ce84f005ad3d369c1f795ef1e2027fbf6e8abf8953e10993753e` |

The local staging run succeeded in 11 seconds, with 55 executed tasks and 16 up-to-date. It produced 185 regular stage files
(37 primary files, each with matching MD5, SHA-1, SHA-256 and SHA-512 sidecars) for seven distinct coordinates.
Stage metadata, POM versions and internal dependency versions matched the qualified version. The three checked JVM library
JARs from `check` were byte-identical to their newly versioned output and staged copies:

| Artifact | Bytes | SHA-256 |
| --- | ---: | --- |
| `pathway-session-jvm` | 91858 | `f5218ce7b558b23917006df3a66e12a8304486fdaa416f72612e3efdb1a9b517` |
| `pathway-testkit-jvm` | 3745 | `c4cb684f664abab6e1232154a8f6750a249dde8c3ead289d62b0a07a4661d3ac` |
| `pathway-websocket-jvm` | 123923 | `055960dd23d43993e2cd857930d75cc682eb7aaff68729e9ea953dbc7d86f010` |

Only local staging was performed; this is not a public release or a claim that remote CI has run.

## Evidence boundary

The fairness tests use deterministic local policy time and exact reservation/selection counts, including the small-message
credit starvation regression. The secure writer test uses actual verified TLS loopback sockets and observes both successful
remote application polling of a known payload and delivery of the real native writer callback as separate events.
Only the callback delivery is gated; it is not evidence that the underlying TLS or TCP writer is stalled.
The 200 ms deadline in that controlled case is advanced by a deterministic atomic test clock, not a wall-time or WAN latency SLA.
A second actual peer makes independent progress while the first completion remains held; credit remains charged after
expiry until the exact held callback is delivered. A genuine abnormal loopback disconnect permits a fresh typed acquisition,
whereas local cancellation, policy/deadline closure, unknown provenance and disallowed protocol statuses do not authorize a retry.

The tracked writer measures local admission, reservation and local engine completion, not TCP acknowledgment, kernel/TLS
buffer occupancy, remote delivery or application acknowledgment. Reliable bytes already handed to a WebSocket stream cannot
be superseded or reordered. Neither sustained production capacity, aggregate throughput, inter-region latency nor WAN behavior
is qualified by this run.
