plugins {
    `maven-publish`
}

// Maven Local is Gradle's normal publishToMavenLocal destination, including -Dmaven.repo.local.
// No repository or credential is needed for ordinary build, check or local publication.
val remote = providers.gradleProperty("publishRemote").map {
    require(it == "true" || it == "false") { "publishRemote must be true or false." }
    it == "true"
}.orElse(false).get()

val requested = gradle.startParameter.taskNames.map { it.substringAfterLast(':') }
val github = remote && requested.any { it.startsWith("publish") && it.endsWith("ToGitHubPackagesRepository") }
val reposilite = remote && requested.any { it.startsWith("publish") && it.endsWith("ToReposiliteRepository") }
if (remote) {
    require("publish" !in requested && (github || reposilite)) {
        "Remote publishing requires an explicit named repository publication task, not aggregate publish."
    }
}

publishing {
    repositories {
        if (github) {
            val repository = providers.gradleProperty("githubRepository")
                    .orElse(providers.environmentVariable("GITHUB_REPOSITORY"))
                    .orElse("AxieFeat/Pathway").get()
            require(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+").matches(repository)) { "Invalid GitHub repository." }
            val actor = providers.gradleProperty("gpr.user").orElse(providers.environmentVariable("GITHUB_ACTOR"))
                    .orElse(providers.environmentVariable("GITHUB_REPOSITORY_OWNER"))
            val token = providers.gradleProperty("gpr.key").orElse(providers.environmentVariable("GITHUB_TOKEN"))

            maven {
                name = "GitHubPackages"
                url = uri("https://maven.pkg.github.com/$repository")
                credentials {
                    username = requireNotNull(actor.orNull?.takeIf { it.isNotBlank() }) { "GitHub Packages requires an actor." }
                    password = requireNotNull(token.orNull?.takeIf { it.isNotBlank() }) { "GitHub Packages requires a token." }
                }
            }
        }
        if (reposilite) {
            val expectedChannel = if (project.version.toString().endsWith("-SNAPSHOT")) "snapshots" else "releases"
            val channel = providers.gradleProperty("reposilite.channel")
                    .orElse(providers.environmentVariable("PUBLISHING_CHANNEL"))
                    .orElse(expectedChannel).get()
            require(channel == expectedChannel) { "Reposilite releases/snapshots channel must match the selected version." }
            val user = providers.gradleProperty("reposilite.user").orElse(providers.environmentVariable("REPOSILITE_USERNAME"))
            val token = providers.gradleProperty("reposilite.token").orElse(providers.environmentVariable("REPOSILITE_TOKEN"))

            maven {
                name = "Reposilite"
                url = uri("https://repo.arial.su/$channel")
                credentials {
                    username = requireNotNull(user.orNull?.takeIf { it.isNotBlank() }) { "Reposilite requires a username." }
                    password = requireNotNull(token.orNull?.takeIf { it.isNotBlank() }) { "Reposilite requires a token." }
                }
            }
        }
    }
}
