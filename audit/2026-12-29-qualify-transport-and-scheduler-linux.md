# Qualify transport callback ownership, binary snapshots and scheduler selection

Actual Linux qualification at source `bd5fccb91ded545481ec04c81215cfbd6c1d4cba`, tree `6e1cabcdb08d5e9721ecdf0dc9ba17a7f913f591`,
including the exact `d466e9176dba2c71eb8f3fdeb640d66eec5e4260` binary-snapshot predecessor and original close/PONG corrections.
These changes preserve current public APIs, payload ownership, local byte/message credit, weighted scheduling, admitted peer rotation,
expiry/cancellation, dependency pins, role graph and defaults. Neither callback completion nor peer queue accounting is a remote delivery
or application replay acknowledgement. Scheduler remains serialized-owner-only. No claimed allocation rate, throughput or latency.

A separate disposable credentialless public artifact resolution warmed the existing Jetty 12.1.16/SLF4J 2.0.20 JVM graph: exactly 15 Jetty
and one SLF4J physical JAR verified by SHA-256. It executed no production/test proof and did not publish. The exact different detached
qualification checkout then ran actual offline Detekt (138 repository Kotlin files plus positive/negative controls) and guarded `clean check`
with `--rerun-tasks`, one worker, no build cache. All six expected Gradle test tasks executed once, producing 170 passing exact method
identities in 50 freshly generated original/copied XML reports: session 47 JVM + 47 Wasm/Node, portable testkit 3 JVM + 3 Wasm/Node,
WebSocket JVM 56, network relay JVM 14. These include real loopback/TLS/timeout/slow consumer tests, callback/borrowed-frame controls,
fragment/maximum-size/offset/partial/read-only/direct and blocked admission ownership regressions, fatal callback cleanup, and three
common sparse-rotation/admission-snapshot/maximum-peer scheduler regressions on both targets.

The local proof records exact UTC build intervals, original and copied XML paths/times/bytes/hashes and six role digests. Source preflight
and all 217 physical tracked Git blobs/modes are retained; previous 164-case prepared gate and historical 43 XML/44 physical Maven files
are unchanged. Actual stock guard raw SHA-256 `049a65feb3793d8c4b3dbfe59c36602db19b4c2058d213b63b209bee7b2158ee`, stock logical receipt
`6a13729120c42c95804925c6cdde6c6b8ef7831c0877d2fea7bdea4a63ee8f96`, style receipt
`b8cb1804b99857c92ff042d64aac8cf40bb6e30abf2a4421eb960f23538bbeeb`, separate warm receipt
`0097bdd296a441b424474e85a35350b57627b02e9fd16942857a6b7b70365cea`. Final aggregate of 69 witness files SHA-256
`0c478243e615648e222f1a8064958365f045a62bf380c8382c4e19a7b15375f9`. No external publishing, new artifact ABI/consumer qualification,
public CI or performance benchmark is asserted by this record. Future scale changes require measurement and preserve public scheduler
semantics; do not infer production server load/throughput from these correctness tests.

Independent final QA additionally reopened all 69 aggregate witness files, both exact 217-file physical inputs, 16 warmed JARs,
all guarded command/status/timing receipts and all 50 original/copy XML files, including all historical identity/stage fences.
The observed three warm/style/stock intervals do not overlap. This audit-only child changes no Kotlin or Gradle source.
