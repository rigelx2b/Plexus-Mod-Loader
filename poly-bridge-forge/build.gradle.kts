plugins {
    id("poly.java-conventions")
}

description = "NeoForge and MinecraftForge bridges: mod metadata analysis and compatibility diagnosis."

dependencies {
    implementation(project(":poly-bridge-api"))
    implementation(libs.tomlj)
    implementation(libs.xz)
}

// ForgePatchSetTest compares PolyLoader's patching with Forge's installer output when given the installer jar, the
// vanilla server classes (server-<mc>-unpacked.jar) and Forge's patched server jar (forge-<version>-server.jar).
tasks.test {
    for (name in listOf("forgeInstaller", "forgeVanillaServer", "forgePatchedServer")) {
        providers.gradleProperty(name).orNull?.let { systemProperty("poly.$name", it) }
    }
}
