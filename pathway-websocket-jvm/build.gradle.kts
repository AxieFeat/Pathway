plugins {
    id("pathway.jvm-library")
    id("pathway.publishing")
}

dependencies {
    api(project(":pathway-session"))

    implementation(libs.jetty.websocket.client)
    implementation(libs.jetty.websocket.server)
}
