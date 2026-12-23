plugins {
    id("game.kmp-library")
    id("game.publishing")
}

kotlin {
    sourceSets.commonMain.dependencies {
        api(project(":pathway-session"))
    }
}
