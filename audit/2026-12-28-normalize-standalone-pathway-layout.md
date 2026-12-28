# Normalize Pathway layout and local publication (2026-12-28 UTC)

- Exact base Pathway a6d97a2a8cf3a98798796ff7f029ae32078e0125. Inspected Arc origin/dev arc.publishing convention (publishingVersion,
  channels, GitHub Packages and Reposilite properties/env), actual four Pathway modules and 129 Kotlin source files. All module
  names and package roots already comply: pathway-* and pathway.session/testkit/websocket subpackages. Existing group pathway.messaging
  is intentional; no package/API/transport implementation rename and no ABI-break claim. No Jetty or dependency change.
- Own pathway.* convention IDs and pathway-build-logic, same local included build only. Root group/version/description is the one
  coordinate selection; default 0.1.0-layout-SNAPSHOT, canonical publishingVersion, historical artifactVersion alias (conflicts fail),
  PUBLISHING_VERSION env, then default. Published artifact IDs/role variants and unpublishable test module preserved.
- Normal publishToMavenLocal, optional standard -Dmaven.repo.local; only group-limited mavenLocal resolution before Maven Central.
  Removed staging task from active build/CI, preserved old audit history. Updated only declared workspace version fields in Wasm lock;
  actual generated lock must be qualified by QA.
- Remote configuration is opt-in -PpublishRemote=true plus exact named destination task, never aggregate publish. Registered only
  the requested GitHub Packages/Reposilite repository; channel/version checked; no credentials loaded for normal local work.
  Manual-only publish workflow, existing verification checks local repository only. Used exact Arc property/env credential names;
  built-in GITHUB_TOKEN packages:write, REPOSILITE_USERNAME/REPOSILITE_TOKEN. No tokens or current credential values accessed.
- Added exact source layout and physical artifact verifier, revised 29 convention hashes and RU migration guide. Static preflight
  passed for all 129 unchanged Kotlin sources and original negative controls; new layout guard passed. Tested the physical verifier on
  the existing read-only 0.1.0-w8.4ceaffc seven-artifact stage (KMP variant .module redirects correctly identify their root component),
  and four negative controls reject mixed group/version, unpublished testkit and mistaking the old stage for the new version.
  No Gradle, Maven publication, native tests, CI or push executed in this lane. New layout artifact and generated lock remain unqualified;
  prior stable branch and user checkout left untouched.
