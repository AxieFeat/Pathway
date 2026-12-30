# Revalidate captured scheduler candidates before credit

The existing immutable registration snapshot supports ready membership retiring a peer during traversal. A later membership evaluation
can instead retire a peer that was already collected, close the whole scheduler, or select an earlier peer that still has pending entries.
The original candidate list then contains a peer no longer eligible for selection. With every collected peer retired, the finite-credit
invariant throws even though a null selection and retired accounting are valid. With an earlier peer now held, its stale candidate can
block another eligible writer.

One bounded in-place filter of the existing candidate list removes no-longer-claimable peers before credit accrual. Registration snapshot,
rotated order and each membership test remain unchanged; newly admitted peers do not enter the current snapshot. No second caller membership
lookup, new collection, payload copy, public API, wire format, dependency, capacity, credit weight or default changes. The scheduler remains
serialized-owner-only; callback side effects during ready membership are not concurrent operations.

A small standalone JVM probe against the archived published layout artifact reproduced both historical failure outcomes: full retirement
threw `No finite byte credit for an admitted entry` with zero retained entries, and a held earlier candidate caused a null outer selection
while another eligible writer remained pending. The ordinary rotation, empty selection and accounting control passed. This archived
artifact predates the rotating-slice allocation optimization; that later source change retained the same one-pass candidate eligibility
and subsequent credit/arbitration logic. This is a historical artifact witness, not a new binary qualification of the candidate.

Three new common tests cover all-peer close during later membership, partial retirement and late admission without snapshot drift, and
an earlier held peer whose next pending entry must not block a different ready writer. The last case also asserts rollback, original FIFO,
one membership per original handle and zero final accounting. Source preflight and diff checks only; Kotlin/JVM, Wasm/Node, native loopback,
published-only role resolution and full producer ABI verification are pending a serialized fresh gate. No benchmark or release claimed.
