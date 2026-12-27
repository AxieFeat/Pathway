# Qualify the transport lifecycle repair

## Exact source and build

The complete executable and test candidate is
`fd8860cad458e3f6983a887480817ab813c66427`, with production implementation unchanged
since `da8ebfb` and additional native callback cases at `96ac916`. Its previous fully
qualified source is `48c82604beda76cdfee0b4021b3a14253de5cfe1`; the latter changes only
documentation from the immutable stage producer `4654b20`. All 185 prior stage members
were rehashed against manifest SHA-256
`686319afa3a09dd078242c788e3b6d08811a3c6111012d00f73c4f7c3149ede9` before use.

The stock build used pinned Eclipse Temurin 25.0.5.1+2 (Windows x64), wrapper Gradle
9.9.4 and Kotlin 2.4.21, offline, two maximum workers, 1280 MiB build heap and 640 MiB
metaspace. Actual commands (the local resource guard supplies wrapper pin checks, no-daemon,
plain console, no build cache and in-process compiler):

- `python -B verification/preflight.py`: 129 tracked Kotlin files, two negative controls,
  convention input checksums verified.
- `./gradlew --offline -p verification/source-quality verifyStyle`: successful, positive
  fixture exit 0, wildcard-import negative exit 2 as required, all 129 repository sources
  exit 0. An initial command-array quoting error in the Windows shell was corrected before
  the actual task ran; no policy or project change was needed.
- `./gradlew --offline -Pkotlin.js.yarn=false check --rerun-tasks`: build successful,
  59 actionable tasks executed. Default version `0.1.0-p0` kept the tracked Wasm package
  lock identical. The successful `kotlinWasmStorePackageLock` never needed a lock rewrite.

## Observed test results

Each test case identity includes module, target, class and name. The XML comparison finds
all prior 141 cases preserved and ten additions, no failures, errors, skipped tests or duplicate
case identities within a target. Reports of JVM and Wasm common tests are distinct executions.

| Module / target | Previous | Candidate | Candidate XML suites |
| --- | ---: | ---: | ---: |
| Portable session / JVM | 44 | 44 | 9 |
| Portable session / Wasm Node | 44 | 44 | 9 |
| Portable testkit / JVM | 3 | 3 | 1 |
| Portable testkit / Wasm Node | 3 | 3 | 1 |
| WebSocket adapter / JVM | 33 | 43 | 17 |
| WebSocket relay/testkit / JVM | 14 | 14 | 6 |
| Total | 141 | 151 | 43 |

The additional adapter cases are the four lifecycle regression controls and six supplemental
callback/atomic tests described in audits 024 and 025. Their earlier red/green logs remain
separate evidence, not extra tests counted in this stock total. The stock run also executed
historical genuine loopback, independent JDK process, pending upgrades, certificate/identity
validation, secure reconnect and tracked secure writer tests. The controlled fake Session
tests establish the specified disconnect invocation and state-machine ordering, not a physical
kernel/TLS destination count or performance benchmark.

## Immutable stage and actual consumer checks

Only after default `check` completed, a separate local staging-only invocation ran:
`./gradlew --offline -Pkotlin.js.yarn=false publishAllPublicationsToStagingRepository
-PartifactVersion=0.1.0-lifecycle.fd8860c -PstagingRepository=<new-local-directory>`.
Build successful (71 actionable tasks, 55 executed and 16 up-to-date). No external publication
or modification of the verified earlier stage was performed. The tracked Wasm lock remains
identical. The new stage contains 185 files; SHA-256 of the filename/size/member-SHA-256
manifest is `246c028b9dea0af6b27f254bfcbe6f37c104aa2b16baa97b989414482460f060`.
Every member was verified again after consumer execution, with no additions or edits.
Each staged JVM executable JAR is byte-identical to the corresponding stock-tested default
JAR, SHA-256:

| Artifact | SHA-256 |
| --- | --- |
| `pathway-session-jvm` | `3e19b10126350442d83210286d551aa0955d3f81c235ec1776afd0a894ea6311` |
| `pathway-testkit-jvm` | `c4cb684f664abab6e1232154a8f6750a249dde8c3ead289d62b0a07a4661d3ac` |
| `pathway-websocket-jvm` | `85c65d848fb3d262df02be107ff212094add246d61c8f250a691ae5453c57453` |

An isolated consumer project resolves the published metadata/artifacts only, filtered to
`0.1.0-transport.4654b20` for the previous stage and `0.1.0-lifecycle.fd8860c` for the new
one. The actual `check`, `verifyConsumerDependencies`, `priorBinaryOnBaseline`,
`priorBinaryOnCandidate`, `priorJavaOnBaseline` and `priorJavaOnCandidate` run succeeded
(25/25 tasks executed). One common published portable echo test passed on JVM and one on
Wasm Node; their XML reports record zero failures, errors and skips. The resolved JVM
compile/runtime, Wasm compile and prior-runtime graphs selected only their expected Pathway
versions; the consumer compile classpaths contain no Jetty modules.

The old Kotlin and Java consumer programs compiled once against the previous stage using
only public API JARs, Kotlin standard library and annotations (no Jetty). All eight emitted
files (seven JVM classes and Kotlin module metadata) retained identical SHA-256 digests
through both executions. The Kotlin binary exercises ordinary full-duplex detached payloads,
tracked local completion and reconnect rejection through actual ephemeral loopback sockets.
The Java binary exercises static factories and real detached message delivery. Both binaries
passed on both immutable stages; no recompile against the new API was involved. The isolated
consumer harness emitted non-fatal Gradle deprecation and missing SLF4J-provider warnings;
these are not project build failures or changes to its dependency graph.

## ABI and integration limit

`javap -protected -s` comparisons are identical for the 55 session and one testkit JVM class
files and the 28 class files rooted in the 18 supported public adapter facades/reconnect
contracts (including nested/companion classes). This checks public/protected constructors,
methods, fields, generic displays and descriptors. All 67 adapter class names are unchanged;
internal implementation method/body changes are intentional, not a guarantee of private JVM ABI.
Neither supported adapter signatures nor consumer compile metadata contain Jetty or internal
adapter types. All 46 concrete Jetty production import lines remain within the internal
`pathway.websocket.jetty` package. No API move, dependency update, wire-format change, policy
baseline expansion or new transport backend was involved.

This qualification is local Windows JVM/Wasm/loopback evidence. Hosted CI and integration
still require separate verification; no WAN, load, physical endpoint count, asynchronous
TLS retirement or pending-upgrade completion-order guarantee is inferred. This audit and
its corresponding Russian documentation are the only changes after the exact qualified source.
