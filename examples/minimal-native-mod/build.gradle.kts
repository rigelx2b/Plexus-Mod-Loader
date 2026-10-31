plugins {
    id("plexus.java-conventions")
}

description = "Smallest Plexus Mod: plexus.mod.json plus a common and a client entrypoint."

dependencies {
    compileOnly(project(":plexus-lifecycle-api"))
    compileOnly(libs.slf4j.api)
}
