import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.tasks.bundling.AbstractArchiveTask

plugins {
    id("pathway.base")
    kotlin("jvm")
    `java-library`
}

val toolchain = extensions.getByType<VersionCatalogsExtension>().named("libs").findVersion("jdk").get().requiredVersion.toInt()

kotlin {
    jvmToolchain(toolchain)
    explicitApi()

    sourceSets {
        named("main") {
            kotlin.setSrcDirs(listOf("jvmMain/kotlin"))
            resources.setSrcDirs(listOf("jvmMain/resources"))
        }

        named("test") {
            kotlin.setSrcDirs(listOf("jvmTest/kotlin"))
            resources.setSrcDirs(listOf("jvmTest/resources"))
        }
    }
}

java {
    withSourcesJar()
}

dependencies {
    testImplementation(kotlin("test-junit"))
}

tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

plugins.withId("maven-publish") {
    extensions.configure<PublishingExtension> {
        publications.create<MavenPublication>("jvm") {
            from(components["java"])
        }
    }
}
