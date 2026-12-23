plugins {
    `maven-publish`
}

group = providers.gradleProperty("artifactGroup").get()
version = providers.gradleProperty("artifactVersion").get()

val staging = providers.gradleProperty("stagingRepository").map(::file)
        .orElse(rootProject.layout.buildDirectory.dir("staging-repository").map { it.asFile })

publishing {
    repositories {
        maven {
            name = "staging"
            url = staging.get().toURI()
        }
    }
}
