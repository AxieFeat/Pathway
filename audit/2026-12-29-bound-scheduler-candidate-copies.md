# Avoid intermediate scheduler rotation copies

## Evidence and scope

`OutboundScheduler.claimNext` is called for one writer selection at a time. With up to 1,024 registered peers, the previous
source snapshots registration order, creates `drop` and `take` slice lists, concatenates their rotated order, then filters
by membership and availability into another list. Registration and readiness are separate concepts: a held writer must not
prevent another ready peer from claiming, and ready-set iteration order must not affect rotation.

Keep the original registration snapshot and exact split (`first id >= resumeAt`, or zero); fill the bounded candidate
list directly with one wrapped traversal in exactly the original membership-check order. There is no map iterator retained
across a caller-provided set membership query, so retirement/new admission during that query does not insert a new peer
into the already captured registration snapshot. Actual candidate membership still uses current eligibility *after* the
membership query. Do not claim concurrent thread safety: the scheduler API remains serialized-owner-only. No change to
credit accrual, weighted lane order, residence/termination, reservations, acknowledgement, peer identity, wire format,
limits, dependencies or API. This eliminates the intermediate slice/concatenation operations by source; Kotlin runtime
may already optimize empty/singleton cases. No measured latency, throughput or allocation-byte improvement is asserted.

## Verification

Three new common tests cover sparse rotated readiness with the next registered peer retired and a new peer admitted, a
caller-supplied membership observation that retires the currently visited peer and admits another (the new peer is only
considered on a later claim), and sparse readiness at the actual maximum registration bound of 1,024. The fixtures
check actual selected identities and residual accounting, not an unrelated sort algorithm. Existing weighted byte/class
fairness, stalled writer, age, cancellation and ownership tests are preserved. Source layout/convention preflight and diff
check are required; actual JVM/Wasm test execution remains pending, as does independent review. This candidate descends
from the separately sealed binary-copy source candidate and must not replace its already prepared qualification input.
