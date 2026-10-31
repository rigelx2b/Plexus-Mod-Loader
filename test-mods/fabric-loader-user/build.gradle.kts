plugins {
    id("plexus.java-conventions")
}

description = "Fabric mod that uses Fabric Loader's internal FabricLauncherBase, which Plexus Mod Loader does not provide; the link check must block it."

dependencies {
    compileOnly(libs.fabric.loader) { isTransitive = false }
}
