plugins {
    id("plexus.java-conventions")
    id("plexus.minecraft-compile")
}

description = "Forge API adapters that run next to NeoForge (Forge on NeoForge, ADR-0051 81), compiled against NeoForge 26.2's patched game."

dependencies {
    compileOnly(variantOf(libs.neoforge.universal) { classifier("universal") }) { isTransitive = false }
    compileOnly(libs.neoforge.bus) { isTransitive = false }
    compileOnly(libs.neoforge.fml.loader) { isTransitive = false }
    compileOnly(variantOf(libs.neoforge.mergetool.api) { classifier("api") }) { isTransitive = false }
    // Forge's API, from the jars the NeoForge host puts among NeoForge's loader libraries (F-N2).
    compileOnly(variantOf(libs.forge.universal) { classifier("universal") }) { isTransitive = false }
    compileOnly(libs.forge.eventbus) { isTransitive = false }
    compileOnly(libs.forge.fmlcore) { isTransitive = false }
    compileOnly(libs.forge.javafmllanguage) { isTransitive = false }
    compileOnly(libs.forge.forgespi) { isTransitive = false }
    compileOnly(libs.forge.mergetool.api) { isTransitive = false }
    compileOnly(libs.jspecify)
    compileOnly(libs.jetbrains.annotations)
    // ForgeTransfersTest runs NeoForge's transactions and Forge's energy storage, which need no game.
    testImplementation(variantOf(libs.neoforge.universal) { classifier("universal") }) { isTransitive = false }
    testImplementation(variantOf(libs.forge.universal) { classifier("universal") }) { isTransitive = false }
}

// As plexus-fabric-api-neoforge-v26_2: the client jar NeoForge's own installer patched, ahead of the vanilla jar.
val neoForgeRelease = libs.versions.neoforge.get()
val installNeoForgeClient =
    tasks.register<dev.plexusmodloader.devtools.gradle.minecraft.NeoForgeClientInstallTask>("installNeoForgeClient") {
        description = "Installs NeoForge $neoForgeRelease's client with its own installer, for the patched game classes."
        neoForgeVersion = neoForgeRelease
        // The installer Plexus Mod Loader itself checks for 26.2 (plexus-bridge-forge, neoforge-releases.properties).
        installerSha1 = "70f09ae3a331bea6f247a20f08219eda00c15e4b"
        javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
        clientDirectory.set(
            layout.dir(provider { gradle.gradleUserHomeDir.resolve("caches/plexus-neoforge/$neoForgeRelease/client") }),
        )
    }
val patchedGame = files(installNeoForgeClient.map {
    it.clientDirectory.file(
        "libraries/net/neoforged/minecraft-client-patched/$neoForgeRelease/minecraft-client-patched-$neoForgeRelease.jar",
    )
}).builtBy(installNeoForgeClient)
sourceSets.main { compileClasspath = patchedGame + compileClasspath }

tasks.withType<JavaCompile>().configureEach {
    // The game jar names annotations that are not on the class path, and the adapters implement what Forge and NeoForge
    // mark deprecated, as Forge mods still use it.
    options.compilerArgs.add("-Xlint:-classfile")
    options.compilerArgs.add("-Xlint:-deprecation")
    options.compilerArgs.add("-Xlint:-removal")
}

// Packed into plexus-bridge-forge, whose NeoForge host defines it among NeoForge's loader libraries.
tasks.jar {
    archiveFileName = "forge-adapters.jar"
    manifest { attributes("Automatic-Module-Name" to "dev.plexusmodloader.forge.adapters") }
}
configurations.consumable("forgeAdapterElements") {
    outgoing.artifact(tasks.jar)
}
