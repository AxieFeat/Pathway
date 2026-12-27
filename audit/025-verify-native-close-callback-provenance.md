# Verify native close callbacks and atomic write provenance

## Scope and method

Independent review of the preceding lifecycle repair identified a gap: the original
`CloseProvenanceTest` exercised the timer fallback but did not exercise the actual native
close-failure callback or assert the order inside the new `failWrite` owner transition.
The executable transport implementation remains exactly `da8ebfb6e7296e7c4ac66317afb190fc703ed63f`.
Test-only candidate `96ac9162b714985bde2caf0415dd0c66663c2f8a` adds those checks. No production,
Gradle, source rules, dependency, public signature or retry-policy changes were made.

The immutable prior staged adapter/session JARs were checked again against SHA-256
`29dfaab5a6feba16869cd1c5dd4f4f548759ba51d2ee95b20b6979ca2202c73b` and
`3e19b10126350442d83210286d551aa0955d3f81c235ec1776afd0a894ea6311` respectively.
With pinned JDK 25.0.5.1+2/Kotlin 2.4.21, the four engine-callback tests and entry point were
compiled exactly once against that prior adapter, with `-jvm-target 25` and module friend path.
They exercised actual `JettyPeer.send`, `drive`, `requestClose`, callback failure and `onWebSocketClose`
through a controlled fake Session; an unregistered fixture peer lets the test manually drive the
real adapter state machine rather than start the deadline timer. No real network, GPU, external
service or heavy Gradle task is involved. The prior test binary was then executed against the three
freshly emitted corrected implementation classes ahead of the same prior stage. All six emitted
callback-test class files had identical SHA-256 digests before and after the two runs.

## Observed red/green outcomes

| Actual callback control | Prior immutable JAR | Patched implementation |
| --- | --- | --- |
| Binary-write failure reaches the real engine callback | Passed | Passed |
| Failed native Close action with no recorded intent | Failed: status 1011, `LOCAL_CANCEL` | Passed: status 1011, `TRANSPORT_FAILURE` |
| Failed native Close with earlier local request | Passed: earlier intent retained | Passed |
| Timer sees portable `WRITE_FAILED`, then native Close callback fails | Failed: status 1011, `LOCAL_CANCEL` | Passed: status 1011, `TRANSPORT_FAILURE` |

Every green control additionally invokes the real late `onWebSocketClose` callback, verifies its
acknowledgment and confirms that the terminal detail, completion status and disconnect count do
not change. The no-prior-intent case deliberately supplies a terminal portable core without
adapter origin to test the defensive native close callback independently of the fallback rule;
it is not a claim that normal decoded peer-close processing omits its origin. The failed-write
case recreates the documented callback/timer interval with the real portable lease and actual
native Close action callback.

A separate two-case direct test of the new internal `failWrite` method compiles with the patched
implementation. Its delegated `OutboundWrite.fail` checks that the hub monitor is owned and that
origin has already been recorded at the moment of lease failure. Both cases passed: new engine
failure records `TRANSPORT_FAILURE`, while earlier `LOCAL_REQUEST` survives. The older binary
has no `failWrite` entry point, so these two new method-level tests are candidate-only; no red
baseline is asserted for them.

All six supplemental controls passed on the candidate. Compiler resources were one processor and
384 MiB heap; each test JVM one processor and 256 MiB. The earlier red-three/green-four evidence
is preserved. The unchanged preflight passed all 129 tracked Kotlin files and its two negatives;
the exact checksum-pinned Detekt 1.23.8 direct source policy produced 0, expected 2, and 0 for
positive, negative and 129 repository sources respectively.

## Qualification boundary

The new evidence resolves the specific callback/atomic-testing gap, not the remaining physical
socket/TLS or delayed upgrade-retirement bounds. Full configured Gradle JVM/Wasm checks, new
local immutable staging and published consumer qualification are still queued for the complete
candidate; no external publication or remote branch update has been performed. The source
change since the prior candidate is only tests and this audit/documentation.
