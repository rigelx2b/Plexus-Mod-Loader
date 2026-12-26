plugins {
    id("plexus.java-conventions")
    id("plexus.minecraft-compile")
}

description = "Forge API adapters that run next to NeoForge (Forge on NeoForge, ADR-0051 160), compiled against NeoForge 26.1's patched game."

// The 26.2 adapters, whose helpers this module's use.
val adapters262 = configurations.create("adapters262") {
    isCanBeConsumed = false
    isTransitive = false
}

dependencies {
    adapters262(project(path = ":plexus-forge-on-neoforge-v26_2", configuration = "forgeAdapterElements"))
    compileOnly(files(adapters262))
    compileOnly(variantOf(libs.neoforge261.universal) { classifier("universal") }) { isTransitive = false }
    compileOnly(libs.neoforge.bus) { isTransitive = false }
    compileOnly(libs.neoforge.fml.loader) { isTransitive = false }
    compileOnly(variantOf(libs.neoforge.mergetool.api) { classifier("api") }) { isTransitive = false }
    // Forge's API, from the jars the NeoForge host puts among NeoForge's loader libraries (F-N2).
    compileOnly(variantOf(libs.forge261.universal) { classifier("universal") }) { isTransitive = false }
    compileOnly(libs.forge.eventbus) { isTransitive = false }
    compileOnly(libs.forge.fmlcore) { isTransitive = false }
    compileOnly(libs.forge.javafmllanguage) { isTransitive = false }
    compileOnly(libs.forge.forgespi) { isTransitive = false }
    compileOnly(libs.forge.mergetool.api) { isTransitive = false }
    compileOnly(libs.jspecify)
    compileOnly(libs.jetbrains.annotations)
}

// As plexus-fabric-api-neoforge-v26_2: the client jar NeoForge's own installer patched, ahead of the vanilla jar.
val neoForgeRelease = libs.versions.neoforge261.get()
val installNeoForgeClient =
    tasks.register<dev.plexusmodloader.devtools.gradle.minecraft.NeoForgeClientInstallTask>("installNeoForgeClient") {
        description = "Installs NeoForge $neoForgeRelease's client with its own installer, for the patched game classes."
        neoForgeVersion = neoForgeRelease
        // The installer Plexus Mod Loader itself checks for 26.1 (plexus-bridge-forge, neoforge-releases.properties).
        installerSha1 = "7d9f928b8d34fcbb1ea7bad30f6c4849bab4aef7"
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

// Merged into forge-adapters.jar by plexus-forge-on-neoforge-v26_3.
configurations.consumable("forgeAdapterElements") {
    outgoing.artifact(tasks.jar)
}
