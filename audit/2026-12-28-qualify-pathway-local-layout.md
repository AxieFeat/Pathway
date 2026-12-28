# Qualify standalone Pathway local publication (2026-12-28 UTC)

- Independently qualified the exact source `526e31bf83858cb80bd6d509eb52637cee9f05ce`.
  The actual standalone Gradle project model contains the four expected modules and only the local `:build-logic` included build.
  All 151 stock tests passed; the style gate accepted all 129 repository sources and its positive/negative controls behaved as expected.
- Executed actual `publishToMavenLocal` offline with `-PpublishingVersion=0.1.0-layout-SNAPSHOT` and an explicitly isolated Maven repository:
  `-Dmaven.repo.local=E:\Projects\Aurora-workspace\maven-layout`. This is a dedicated qualification repository, not the user's default
  `~/.m2` repository. The command receipt records exit code zero; no GitHub Packages or Reposilite upload was executed.
- The physical publication contains 44 files in seven artifact directories under `pathway/messaging`: `pathway-session`,
  `pathway-session-jvm`, `pathway-session-wasm-js`, `pathway-testkit`, `pathway-testkit-jvm`, `pathway-testkit-wasm-js` and
  `pathway-websocket-jvm`; the test-only `pathway-websocket-testkit-jvm` is not published. Verified actual payload SHA-256,
  POM and Gradle module coordinates, variant redirects, constraints, capabilities and package/metadata contents.
- A separate foreign consumer (no producer composite) resolved the exact expected ten physical artifact paths/hashes. Its three
  actual tests passed: the JVM session/testkit round trip, JVM public websocket adapter availability without starting a network,
  and the Wasm/Node session/testkit round trip. The isolated published stage was unchanged by consumer verification.
- Evidence: `evidence/Pathway-project-layout-qualification-01/qualification.json`, SHA-256
  `cfcd34e21de324f923615b8cf3ba04d3ada6553344603f7b509e821ed0029b29`; includes exact commands, logs, physical files and
  resolved dependency graph. This audit-only follow-up does not alter qualified source, publication coordinates or the working ABI.
  No remote upload, default local Maven modification, Aurora runtime activation, IDE GUI import or push is claimed.
