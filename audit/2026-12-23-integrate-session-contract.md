# Record independent acceptance of the bounded session core

The implementation at `ed96b992a5dba0c9a0978088d8c77f3e45573cae` already descends from the final portable foundation. No merge or history rewrite was necessary. Updated the repository overview to describe the actual APIs and their non-network boundary.

The producer executed 25 checks per runtime. A second checkout published byte-identical content for all 24 version-specific JAR, KLIB, POM and Gradle module files. A separate binary-only consumer executed four ownership/admission cases on each of JVM and Wasm and confirmed the expected missing-coordinate failure against an empty local Maven directory. This is not a socket, TLS or latency benchmark.
