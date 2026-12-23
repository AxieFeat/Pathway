# Pathway

A transport library for ordered, complete binary messages. The portable core contains **no socket, TLS implementation or application-specific protocol**. The first release slice exposes a single-owner session state machine, bounded queues and revocable read/write borrows; the independent testkit provides a deterministic in-memory echo.

- `pathway-session`: admission, per-direction and group quotas, retained/in-flight ownership, monotonic deadlines and idempotent terminal cleanup.
- `pathway-testkit`: a controlled two-endpoint binary echo for integration tests.

```sh
./gradlew --no-daemon check
./gradlew --no-daemon publishAllPublicationsToStagingRepository \
  -PartifactVersion=<unique-source-version> -PstagingRepository=<absolute-directory>
```

The JVM and Wasm/Node variants are verified separately. Returned `ACCEPTED` means local admission, not peer processing. An in-flight write retains its reservation until completion, failure or close. Copy borrowed data only when ownership must outlive the callback. Staging is local and does not publish to an external service.
