import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.tasks.bundling.AbstractArchiveTask
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    id("pathway.base")
    kotlin("multiplatform")
}

val toolchain = extensions.getByType<VersionCatalogsExtension>().named("libs").findVersion("jdk").get().requiredVersion.toInt()

val sourcesRoot = rootProject.layout.projectDirectory.asFile.absolutePath

kotlin {
    jvmToolchain(toolchain)
    explicitApi()

    jvm()

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        // Keep developer checkout paths out of portable IR and KLIB fingerprints.
        compilerOptions {
            freeCompilerArgs.add("-Xklib-relative-path-base=$sourcesRoot")
        }

        nodejs()
    }

    sourceSets {
        configureEach {
            kotlin.setSrcDirs(listOf("${name}/kotlin"))
            resources.setSrcDirs(listOf("${name}/resources"))
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}
