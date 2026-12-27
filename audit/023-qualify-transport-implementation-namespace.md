# Qualify the isolated transport implementation namespace

## Producer and admission

- Exact executable source: `4654b20aaf5566644e5e9877b008b36b31efbad3`.
- Tree: `33143b0856a1d5b2ae6e0059fe344c156a9d2e94`.
- Prior source comparison: `267b74498d59fb5df512fa7023f29c49957b7824`.
- New local stage: `pathway.messaging:*:0.1.0-transport.4654b20`.
- Environment: Windows x64, pinned Eclipse Temurin 25.0.5.1+2, Gradle wrapper 9.9.4,
  Kotlin 2.4.21, cached Jetty 12.1.16, no external repository publication, at most two workers.

The immutable prior stage `0.1.0-w8.4ceaffc` was produced at
`4ceaffcb252ea548d04f8b12c549a2f5952381ee`. Every one of its 185 manifest members matched
its recorded size and SHA-256. A Git comparison confirmed that the entire difference between
that producer and `267b744` is the qualification audit document; all module source trees,
Gradle inputs, wrapper metadata and tracked package lock are identical. This is the exact
prior compilation input, not a guessed older-compatible release.

## Reproduction and failures

The actual configured gates used the pinned wrapper and cached dependencies. Commands below
omit only machine-specific staging paths and JVM process-size restrictions:

```sh
python -B verification/preflight.py
python -B verification/transport-packages/verify_namespace.py
./gradlew --offline --no-daemon --max-workers=2 -p verification/source-quality verifyStyle
./gradlew --offline --no-daemon --max-workers=2 --no-build-cache --rerun-tasks -Pkotlin.js.yarn=false check
./gradlew --offline --no-daemon --max-workers=2 --no-build-cache -Pkotlin.js.yarn=false \
  publishAllPublicationsToStagingRepository \
  -PartifactVersion=0.1.0-transport.4654b20 -PstagingRepository=<new-local-stage>
git diff --exit-code -- kotlin-js-store/wasm/package-lock.json
```

The initial attempt combined `check` and staging with the unique version override. The actual
`kotlinWasmStorePackageLock` check rejected it: the diff consisted exactly of four workspace
package versions changing from `0.1.0-p0` to `0.1.0-transport.4654b20`. No dependency changed.
A second ordinary-version attempt also failed because the generated package JSON tasks were
up-to-date against those stale workspace outputs. Both failures were retained. The generated
Wasm workspace was moved intact within ignored build output; no tracked lock, source, rule,
or version declaration was edited. A fresh ordinary stock build passed with the original lock,
then the staging-only command passed with the unique version. This follows the documented
separation between stock tests and uniquely versioned staging.

Source checks: 125 tracked Kotlin files and two negative preflight controls; exact normalized
bodies/imports of 58 adapter Kotlin files with five source mutation negatives. Detekt's configured
positive, negative and repository controls actually returned 0, expected 2, and 0 respectively,
with 125 repository source files. No exemptions or baseline changes.

## Stock results

The complete fresh `check` executed all 59 actionable tasks successfully (55 s). Actual XML:

| Target | Tests | Failures/errors/skips |
| --- | ---: | ---: |
| Session JVM | 44 | 0 / 0 / 0 |
| Session Wasm/Node | 44 | 0 / 0 / 0 |
| Portable testkit JVM | 3 | 0 / 0 / 0 |
| Portable testkit Wasm/Node | 3 | 0 / 0 / 0 |
| WebSocket JVM | 33 | 0 / 0 / 0 |
| JVM network testkit | 14 | 0 / 0 / 0 |
| **Total** | **141** | **0 / 0 / 0** |

39 XML suites include the existing real loopback, TLS and reconnect tests, native-write ledger,
fragment/upgrade budgets, and the added relay partial-registration case. No external service,
WAN benchmark or application-specific protocol was exercised.

Separate local staging succeeded (71 actionable tasks, 55 executed/16 up-to-date). All 185
new stage files were hashed; manifest SHA-256 is
`686319afa3a09dd078242c788e3b6d08811a3c6111012d00f73c4f7c3149ede9`.
These three staged JVM library JARs exactly matched the actual tested default-version JARs:

| Artifact | SHA-256 |
| --- | --- |
| pathway-session-jvm | `3e19b10126350442d83210286d551aa0955d3f81c235ec1776afd0a894ea6311` |
| pathway-testkit-jvm | `c4cb684f664abab6e1232154a8f6750a249dde8c3ead289d62b0a07a4661d3ac` |
| pathway-websocket-jvm | `29dfaab5a6feba16869cd1c5dd4f4f548759ba51d2ee95b20b6979ca2202c73b` |

The Wasm session and testkit staged KLIBs have SHA-256
`b8f79e1136e684dd586c8c3576dbce7b81e57d770e81f40019bc989b19dbf76a` and
`0537fac501119b6a0b2992dff27f948aaf0c29dcddbd33a8aab58dd9186104b0` respectively.
The tracked npm lock remained byte-for-byte unchanged after both successful runs.

## Binary linkage and separate published consumer

The JDK 25 `javap -public -s` comparison of actual JARs was exact for all 55 session JVM class
files and the one testkit JVM class. For the adapter, the 18 supported public facade/reconnect
roots and all 28 of their class files (including companions and nested classes) retained exact
public descriptors, generic declarations, constructors, default/bridge members and exceptions.
The public signatures contained no Jetty or concrete new implementation-package types.
The class inventory had 31 shared adapter class names and exactly 36 old/new name pairs within
the 17 relocated internal families. Old accidental JVM access to these internal types is not
binary compatible; no alias was added. This is a structural ABI comparison, not a claim that
private/internal code or every metadata annotation is unchanged.

An isolated standalone Gradle consumer used staged Maven coordinates only, not project/source
substitution. Its resolved JVM and Wasm compilation variants all selected the new version;
the old runtime fixture selected only the verified prior version. Jetty was absent from the
actual candidate consumer compile configurations. Fresh common JVM and Wasm/Node consumer
tests both passed using `BinaryEcho`, detached/empty payloads and the public maximum-message
bound. The separate consumer run executed all 25 actionable tasks successfully (20 s).

Compiled separate Kotlin 2.4.21 and javac 25 binaries exactly once using the old adapter/session
JARs and Kotlin support libraries, with no Jetty on their compile classpath. Those same class
files ran successfully on both the old stage and the new stage (four JavaExec tests); the Kotlin
fixture verified the code-source artifact version on each run. Its public default factories,
ordinary bidirectional loopback, tracked local completion, orderly close and initial/terminal
refusal reconnect paths passed. The Java fixture invoked the static listener/client factories
and exchanged opaque bytes. The class file SHA-256 values before runtime execution were:

- Kotlin entry class: `133061978fea695a85f20b4e402216501b16f5c2fe84ca8a2be7082c6386b3c0`.
- Java entry class: `bd6039eff685180a48930e0ea3335954368afbece845e1e4dcde19f768edd266`.

No staged artifacts were overwritten, uploaded or labeled as a new release. These results do
not qualify unmeasured disconnect ordering races, sustained throughput, browser WebSocket,
UDP/QUIC support, deliberate stage-substitution failures or future alternative backends.
The source/bytecode/build results concern the exact executable producer above; this audit is
a documentation-only descendant.
