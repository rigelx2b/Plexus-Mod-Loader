plugins {
    id("plexus.java-conventions")
}

description = "Plexus client mod that plays in the world for a while, then saves and quits as a player does."

dependencies {
    compileOnly(project(":plexus-lifecycle-api"))
    compileOnly(libs.slf4j.api)
}
