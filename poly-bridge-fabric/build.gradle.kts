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
