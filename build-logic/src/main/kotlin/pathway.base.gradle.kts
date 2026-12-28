plugins {
    base
}

if (project == rootProject) {
    val configuredGroup = providers.gradleProperty("group").get()
    require(configuredGroup == "pathway.messaging") { "Unexpected Pathway artifact group." }
    val canonical = providers.gradleProperty("publishingVersion")
    val legacy = providers.gradleProperty("artifactVersion")
    require(!canonical.isPresent || !legacy.isPresent || canonical.get() == legacy.get()) { "Conflicting publishing version overrides." }

    val selected = canonical.orElse(legacy)
            .orElse(providers.environmentVariable("PUBLISHING_VERSION"))
            .orElse(providers.gradleProperty("version"))
            .get()
    require(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,79}").matches(selected)) { "Invalid Pathway publishing version." }
    group = configuredGroup
    version = selected
    description = providers.gradleProperty("description").get()
} else {
    // All publications and transitive project coordinates use the one root selection.
    group = rootProject.group
    version = rootProject.version
    description = rootProject.description
}
