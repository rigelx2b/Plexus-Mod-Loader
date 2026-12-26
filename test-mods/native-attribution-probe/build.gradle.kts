plugins {
    id("plexus.java-conventions")
}

description = "Plexus Mod that reports how Plexus Mod Loader attributes classes a host loader defined (ADR-0055)."

dependencies {
    compileOnly(project(":plexus-lifecycle-api"))
    compileOnly(libs.slf4j.api)
}
