# Verify a detached two-ended echo on both runtimes

Added a small testkit entry point: `BinaryEcho.roundTrip(payload)`. It opens two distinct endpoints on a fixed virtual clock and moves one complete binary message through both local write and read boundaries in each direction. The caller receives a detached array. The fixture has two admission slots and a two-message shared budget. Its copies are deliberate test-adapter behavior, not a zero-copy claim.

The independent small vector is `00 7f 80 ff 00`; its SHA-256 is `afa4f7c60e60038f4086aaf46b6a89a13f363d7326dba29fb9505ef8789164f6`. The full vector has 65,536 bytes with byte `i % 251` at each offset; its SHA-256 is `4b640d85ab3ba30fd02c9fc9db4a8928f416322ad27022ea58a65aaee68a4df2`. Tests also deliver a real empty message and reject 65,537 bytes.

Verification: `./gradlew --no-daemon -Pkotlin.js.yarn=false check` completed successfully on Temurin 25.0.5.1, Gradle 9.9.4, Kotlin 2.4.21 and Node 26.2.0. The emitted JUnit XML contained 22 session cases and 3 echo cases on JVM, plus the same 22 and 3 on Wasm/Node: 50 target/case executions, no skips, failures or errors. The stalled-writer fixture performs 2,048 rejected writes while a second connection advances under the remaining budget. Its assertions verify accounting, not measured memory usage or network fairness. The pinned source analyzer reported no configured findings across 22 Kotlin files.

Not exercised: real WebSocket connections, TLS, fragmentation/reassembly, reverse proxies, kernel buffers, packet loss, reconnect or load on physical hosts. There is no unreliable subchannel, application scheduler or automatic replay. An external consumer must still verify the staged publications before accepting the portable API.
