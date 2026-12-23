plugins {
    id("game.jvm-library")
    id("game.publishing")
}

dependencies {
    api(project(":pathway-session"))

    implementation(libs.jetty.websocket.client)
    implementation(libs.jetty.websocket.server)
}
