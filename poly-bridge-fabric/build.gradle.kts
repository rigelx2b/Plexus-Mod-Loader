plugins {
    id("poly.java-conventions")
}

description = "Fabric bridge: fabric.mod.json analysis and entrypoint-only Fabric mod loading."

dependencies {
    implementation(project(":poly-bridge-api"))
    implementation(libs.gson)
    // Only the net.fabricmc.api entrypoint interfaces are used; Fabric Loader itself never starts.
    api(libs.fabric.loader) { isTransitive = false }
}

// The Fabric Loader API version on the class path; mods that require "fabricloader" are checked against it.
tasks.processResources {
    val fabricLoaderVersion = libs.versions.fabricLoader.get()
    inputs.property("fabricLoaderVersion", fabricLoaderVersion)
    filesMatching("dev/polyloader/compat/fabric/fabric-bridge.properties") {
        expand("fabricLoaderVersion" to fabricLoaderVersion)
    }
}
