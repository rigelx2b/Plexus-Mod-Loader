plugins {
    id("plexus.java-conventions")
}

description = "Plexus Mod that requires a Fabric library."

dependencies {
    compileOnly(project(":plexus-lifecycle-api"))
    compileOnly(libs.slf4j.api)
    compileOnly(project(":test-mods:fabric-library"))
    // FabricLib implements a Fabric interface, so compiling against it needs that interface too.
    compileOnly(libs.fabric.loader) { isTransitive = false }
}
