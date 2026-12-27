# Normalize selector registration and fixture methods

Baseline: `267b74498d59fb5df512fa7023f29c49957b7824`. Scope: the local bounded TCP test fixture only, not the WebSocket implementation or its native admission policy.

- Replaced two forbidden lateinit keys with explicit nullable private state. `RelayPair.open` still registers client before upstream connect and registration; `prepare` checks both keys after connection, before using selector interests. Failed partial registration still uses the existing pair cleanup; neither cleanup nor disconnect requires the keys. No new socket, lock, owner, retry, or timeout.
- Converted the two Unit-expression public fixture methods into blocks, deliberately retaining their parameter and explicit return types.
- Added `RelayPairRegistrationTest.partialOpenCanReleaseBothChannelsAndTheRegisteredKey`: an unresolved address passed to the internal pair causes failure after the first registration without issuing an upstream network request. It asserts first key exists, upstream key does not, both channels close, first key cancels and both byte meters remain empty. This is a deterministic internal cleanup control, not a production DNS test or proof of native WebSocket admission.

Source diff and preflight checked locally; the new test is not executed. The existing relay stream/bounds/timing/TLS suites, new partial-registration test, and independent public testkit consumer must pass before qualification. No JDK/Gradle/native runtime or publication occurred.
