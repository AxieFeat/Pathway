# Guard the build and its local verification inputs

The Gradle wrapper built and staged 6 Maven publication roots (metadata, JVM, Wasm) in an isolated file repository. The initial production modules intentionally contain no implementation source; NO-SOURCE results are not domain-test passes.

Added a read-only, nonpublishing verification workflow, pinned the exact Temurin archive and wrapper checksums, committed the generated npm workspace lock and checked that it contains no local absolute paths. The shared input manifest detects unreviewed divergences of the vendored conventions, catalog, wrapper or verification rules. The CI action reference is pinned by commit. No release token is needed.

Executed the Gradle check locally and exercised the mandatory Detekt positive and negative controls. The negative file had to fail specifically on WildcardImport with exit code 2. Source preflight also rejects an overlong Kotlin file and a JVM import in common code. Full semantic annotation validation, hardware timing and a live hosted CI run are not implied by these controls.

Removed the unreferenced pre-bootstrap lint configuration after introducing the active standalone checker. Application-specific contracts and private consumers are deliberately absent.
