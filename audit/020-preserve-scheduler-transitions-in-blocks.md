# Preserve scheduler transitions in block-bodied methods

Scope: existing portable scheduler implementation. The complete owner-credit/control structure and iteration order remain unchanged.

`ScheduledPeer.accrue`, `cancel`, and `superseded` now have block bodies; the termination drain has braces. Calls, arguments, visibility, reservation accounting, ordering and public contracts are unchanged. This corrects confirmed syntax/style defects without redesigning scheduling or reducing the cost of a lane scan.

Evidence: source diff and repository preflight. Existing common scheduler tests need a real run on JVM and wasmJs; configured Detekt and external API evidence are still pending. No new speed claim, build, staged artifact or publication.
