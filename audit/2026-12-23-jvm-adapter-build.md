# Isolate the JVM WebSocket adapter in the build

Added a JVM-only library convention with flat `jvmMain`/`jvmTest` directories, an explicit Kotlin API, orderly reproducible archives, source JAR, and an opt-in Java-component Maven publication. The existing portable session module still owns its JVM and Wasm targets. This adapter does not publish an empty Wasm facade or put Jetty into the portable API.

The module exposes only the session dependency; the Jetty 12.1.16 server/client artifacts are implementation dependencies. Local Maven staging continues to use the existing file-only configuration. Updated the convention manifest for exactly the new source and version catalog. This preparatory commit does not claim that a socket, TLS, or a runtime test has run; that belongs to the adapter implementation and its subsequent independent test.
