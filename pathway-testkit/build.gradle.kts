plugins {
    id("pathway.kmp-library")
    id("pathway.publishing")
}

kotlin {
    sourceSets.commonMain.dependencies {
        api(project(":pathway-session"))
    }
}
