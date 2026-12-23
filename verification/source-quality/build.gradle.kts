import java.security.MessageDigest

plugins { base }

repositories { mavenCentral() }

val detektCli = configurations.create("detektCli")
dependencies {
    detektCli("io.gitlab.arturbosch.detekt:detekt-cli:1.23.8:all") { isTransitive = false }
}

val reportRoot = layout.buildDirectory.dir("reports")
val repositoryRoot = projectDir.parentFile.parentFile
val cliDigest = "3afe89a11120303c73c9bdda3d8fe558dd9070a6937d27819ddc04b275381245"

val verifyStyle = tasks.register("verifyStyle") {
    inputs.files(file("detekt.yml"), file("fixtures/Positive.kt.fixture"), file("fixtures/Negative.kt.fixture"))
    inputs.files(fileTree(repositoryRoot) {
        include("**/*.kt")
        exclude("**/.git/**", "**/.gradle/**", "**/.kotlin/**", "**/build/**", "**/node_modules/**")
    })

    doLast {
        val cli = detektCli.singleFile
        val digest = MessageDigest.getInstance("SHA-256")
        cli.inputStream().use { stream ->
            val buffer = ByteArray(65536)
            var count = stream.read(buffer)
            while (count != -1) {
                digest.update(buffer, 0, count)
                count = stream.read(buffer)
            }
        }
        check(digest.digest().joinToString("") { "%02x".format(it) } == cliDigest) { "Unexpected Detekt CLI checksum." }

        val output = reportRoot.get().asFile
        output.mkdirs()
        val javaBin = file(System.getProperty("java.home")).resolve("bin").resolve(
            if (System.getProperty("os.name").startsWith("Windows")) "java.exe" else "java"
        )
        val config = file("detekt.yml")
        val sources = inputs.files.files.filter { it.extension == "kt" }.map { it.canonicalFile }.sortedBy { it.path }
        val controls = listOf("Positive", "Negative")

        val checks = controls.map { name ->
            val target = output.resolve("$name.kt")
            file("fixtures/$name.kt.fixture").copyTo(target, overwrite = true)
            name to listOf(target)
        } + listOf("Repository" to sources)

        checks.forEach { (name, subjects) ->
            if (subjects.isNotEmpty()) {
                val report = output.resolve("$name.txt")
                val process = ProcessBuilder(
                    javaBin.absolutePath, "-jar", cli.absolutePath, "--config", config.absolutePath,
                    "--input", subjects.joinToString(",") { it.absolutePath }, "--report", "txt:${report.absolutePath}"
                ).redirectErrorStream(true).start()
                val message = process.inputStream.bufferedReader().use { it.readText() }
                val status = process.waitFor()

                if (name == "Negative") {
                    check(status == 2 && report.readText().contains("WildcardImport")) { "Unexpected negative control: $status\n$message" }
                } else {
                    check(status == 0) { "Detekt failed for $name: $status\n$message" }
                }

                println("style:$name files=${subjects.size} expectedExit=$status")
            } else {
                println("style:$name files=0 (no production source; controls still executed)")
            }
        }
    }
}

tasks.check { dependsOn(verifyStyle) }
