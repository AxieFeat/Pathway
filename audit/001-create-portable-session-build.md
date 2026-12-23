# 001 — Separate generic session and conformance artifacts

Replaced the empty client/server scaffolding on a feature branch with independently publishable session and testkit modules. Both are Kotlin Multiplatform JVM/Wasm targets using a checked Gradle wrapper, local build conventions and an isolated file-only staging repository. The transport neither embeds upstream application types nor includes private consumer fixtures.

The former default-branch publication job and JitPack settings expected the retired JDK 21 plugins and release behavior. They are not active deployment paths for this new staging-only feature. A real release requires a separate promotion choice. This change contains build boundaries, not a working network session; subsequent checks must distinguish a published empty artifact from a nonempty conformance test.
