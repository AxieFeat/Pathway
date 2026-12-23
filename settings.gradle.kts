pluginManagement {
    includeBuild("build-logic")

    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

rootProject.name = "pathway"

include(":pathway-session", ":pathway-testkit")
include(":pathway-websocket-jvm")

include(":pathway-websocket-testkit-jvm")
