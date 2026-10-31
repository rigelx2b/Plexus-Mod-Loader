plugins {
    id("plexus.java-conventions")
}

description = "Native library that Fabric and Native test mods depend on."

dependencies {
    compileOnly(project(":plexus-lifecycle-api"))
    compileOnly(libs.slf4j.api)
}
