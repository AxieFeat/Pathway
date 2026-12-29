# Retire fatal PONG submission failures

## Evidence and scope

The PONG completion boundary in `d317e41` stopped duplicate inbound acknowledgements and retained demand until a successful acknowledgement returned. Independent source review found two remaining problems: the close-frame origin enum import was missing, and `JettyReadEvents.respondToPing` caught only `RuntimeException`. A synchronous native `sendPong` `Error` therefore escaped while the borrowed frame and connection admission remained unresolved. The native API permits callback completion before the submission returns, so blindly acknowledging failure after an inline callback would also be unsafe.

## Change

Restore the explicit `TerminationOrigin` import. Route all synchronous submission throwables through the same PONG owner. Claim the exact completion before acknowledging failure, make cancellation one-shot, and retain the original fatal submission throwable even if the acknowledgement or cancellation itself throws. The ordinary `RuntimeException` submission contract is unchanged: when the callback has not already completed, it receives the failure and the peer terminates. A conflicting inline callback does not get acknowledged a second time. No public API, message format, transport defaults, dependency or packet allocation changed.

## Verification

The added native-boundary regression uses the real tracked peer and hub behind the controlled Jetty session proxy. Direct synchronous `AssertionError` submission must notify native input failure once, retain the original fatal identity with a throwing acknowledgement suppressed, retire demand/admission, disconnect exactly once, allow replacement admission, and ignore late success/failure completions. Both ordinary and throwing acknowledgement paths execute within a single independent test case. Existing PONG and close regressions remain intact. Source-only checks cover the missing import, exact callback signatures from the pinned native API, the one-shot cleanup path, file layout and `git diff --check`. JVM, Gradle and local transport execution are pending a serialized fresh qualification; no publication is implied.
