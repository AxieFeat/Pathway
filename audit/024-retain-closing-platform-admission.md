# Retain closing platform admission and transport failure provenance

## Scope

Baseline source `48c82604beda76cdfee0b4021b3a14253de5cfe1` is the documentation-only
successor of the fully qualified transport package producer `4654b20`. Its immutable staged
adapter and session JARs were reused as the executable baseline. Candidate source
`da8ebfb6e7296e7c4ac66317afb190fc703ed63f` changes three internal implementation classes,
a public KDoc clarification and two deterministic test files; it does not change public
signatures, wire protocol, Jetty version, Gradle inputs or portable scheduler policy.

## Findings and changes

1. `JettyPeer.finish` previously removed a peer from the platform admission set under the
   owner monitor, then called native `disconnect()` outside that monitor. A second reservation
   could enter this interval while the old established connection's disconnect had not returned.
   The same gap appeared in `SocketUsage.connections`. Remove the cancelled peer from the
   unclaimed acceptance queue immediately, release its portable leases under the monitor, and
   keep its platform reservation until the native disconnect invocation finishes (or the
   existing terminal-close path finishes). Retire that reservation before completing the
   public termination stage. No native call or application continuation is added to the owner lock.
   Detached tracked writes retain their exact prior writer credit until the relevant callback;
   no reservation is transferred to a later peer.

2. The untracked binary-write failure callback previously failed the portable lease under the
   monitor and only recorded `TRANSPORT_FAILURE` in a later `finish` call outside it. A timer
   could observe `WRITE_FAILED`, issue the 1011 close action and leave provenance unknown in
   that interval. Record transport write failure alongside lease failure in the owner section;
   the timer has the corresponding `WRITE_FAILED` fallback. A failed native close callback is
   a transport failure, not an explicit application cancellation. All paths preserve the first
   previously known local request, cancellation, deadline or policy reason.

The exact cached Jetty 12.1.16 implementation was checked with `javap -c`: the public session
`disconnect` delegates to `CoreSession.abort`, which cancels demand and calls `EndPoint.close`.
The admission guarantee stated here is the observed disconnect invocation boundary; it is not
an assertion about every asynchronous TLS teardown or physical/kernel socket at that instant.

## Actual reproducible controls

With pinned JDK 25.0.5.1+2/Kotlin compiler 2.4.21, the tests were compiled directly against
baseline published adapter/session JARs, original Jetty 12.1.16 API support and Kotlin/JUnit
support. `-jvm-target 25 -Xfriend-paths=<baseline-adapter>` gave the test source the ordinary
module-internal fixture access. Compiler heap 384 MiB, one active processor; test runner heap
256 MiB, one active processor. No Gradle task or actual socket connection was invoked for these
controls. The fake Jetty Session gates disconnect and one writer callback with bounded latches;
internal owner state and real staged portable session logic are exercised, not a model substitute.

| Deterministic test | Prior actual binary | Patched implementation |
| --- | --- | --- |
| Capacity one while established disconnect is blocked | Failed: second reservation returned a peer | Passed |
| Cancel tracked write while disconnect is blocked | Failed: platform usage was already zero | Passed: platform slot retained, portable bytes returned, detached write credit held until exact callback |
| Owner observes failed portable write before finalization | Failed: close origin was null | Passed: transport failure |
| First local close intent survives write failure | Passed | Passed |

The same regression source was then compiled with the three changed implementation files
against the exact prior stage; the fresh emitted implementation classes were put first on the
classpath. All four passed, including a nonblocking inline termination continuation that
re-enters the owner after slot retirement and verifies the owner monitor is not held. A late
tracked native callback released the old credit without changing the cancelled ticket.
This is a light overlay compiler/runtime check, not a new fully built or staged adapter.

The ordinary source preflight passed 127 tracked Kotlin sources and its two mutation controls.
The exact checksum-pinned Detekt 1.23.8 CLI was invoked directly with the repository's configured
rules: positive fixture exit 0, negative wildcard fixture expected exit 2, all 127 repository
sources exit 0. No suppression, config, baseline or dependency change. All 46 concrete Jetty
production import lines are still confined to the internal `pathway.websocket.jetty` package.
The prior namespace script compares historical normalized bodies against its package-only base;
its body-equality invariant intentionally does not qualify subsequent lifecycle behavior edits.

## Remaining limits / qualification queue

- Before integration, perform the complete configured `verifyStyle`, JVM/Wasm `check`, unique
  staging-only publication to a new local repository, actual prior-binary consumer checks and
  independent ABI review on this exact candidate. Keep the stock npm package lock unchanged.
- `SocketPeer.termination` explicitly tells callers to dispatch blocking continuations onto
  an application executor. A hostile/blocking inline application callback was not treated as
  a supported workload. The native `PendingUpgrade.retire` callback currently remains a
  dependent of the published termination stage, so relative destination-removal and immediate
  redial ordering is not established by this test. Reproduce with a controlled native cleanup
  delay and a nonblocking capacity-one re-dial before considering callback/executor changes.
- Cancellation before a Jetty Session is installed has separate tagged upgrade teardown;
  the established-disconnect fixture does not establish a physical connection bound for a
  late upgrade or TLS endpoint closure. Measure native destination/connection counts under a
  held actual teardown, not just application accounting. These are remaining risks, not
  claims of another reproduced defect. No new executor, task queue, retry permission or backend
  was introduced; no WAN or sustained throughput result is claimed.
