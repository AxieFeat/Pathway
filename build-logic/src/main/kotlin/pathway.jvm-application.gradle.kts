import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.tasks.bundling.AbstractArchiveTask

plugins {
    id("pathway.base")
    kotlin("jvm")
    application
}

val toolchain = extensions.getByType<VersionCatalogsExtension>().named("libs").findVersion("jdk").get().requiredVersion.toInt()

kotlin {
    jvmToolchain(toolchain)
}

tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}
