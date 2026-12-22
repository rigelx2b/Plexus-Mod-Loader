plugins {
    id("plexus.java-conventions")
    id("plexus.minecraft-compile")
}

description = "Forge API adapters that run next to NeoForge (Forge on NeoForge, ADR-0051 156), compiled against NeoForge 26.3's patched game."

// The 26.2 adapters, which this module's extend and which its jar holds too.
val adapters262 = configurations.create("adapters262") {
    isCanBeConsumed = false
    isTransitive = false
}

// The 26.1 adapters, only for the jar.
val adapters261 = configurations.create("adapters261") {
    isCanBeConsumed = false
    isTransitive = false
}

dependencies {
    adapters261(project(path = ":plexus-forge-on-neoforge-v26_1", configuration = "forgeAdapterElements"))
    adapters262(project(path = ":plexus-forge-on-neoforge-v26_2", configuration = "forgeAdapterElements"))
    compileOnly(files(adapters262))
    compileOnly(variantOf(libs.neoforge263.universal) { classifier("universal") }) { isTransitive = false }
    compileOnly(libs.neoforge.bus) { isTransitive = false }
    compileOnly(libs.neoforge.fml.loader) { isTransitive = false }
    compileOnly(variantOf(libs.neoforge.mergetool.api) { classifier("api") }) { isTransitive = false }
    // Forge's API, from the jars the NeoForge host puts among NeoForge's loader libraries (F-N2).
    compileOnly(variantOf(libs.forge263.universal) { classifier("universal") }) { isTransitive = false }
    compileOnly(libs.forge.eventbus) { isTransitive = false }
    compileOnly(libs.forge263.fmlcore) { isTransitive = false }
    compileOnly(libs.forge263.javafmllanguage) { isTransitive = false }
    compileOnly(libs.forge.forgespi) { isTransitive = false }
    compileOnly(libs.forge.mergetool.api) { isTransitive = false }
    compileOnly(libs.jspecify)
    compileOnly(libs.jetbrains.annotations)
}

// As plexus-fabric-api-neoforge-v26_2: the client jar NeoForge's own installer patched, ahead of the vanilla jar.
val neoForgeRelease = libs.versions.neoforge263.get()
val installNeoForgeClient =
    tasks.register<dev.plexusmodloader.devtools.gradle.minecraft.NeoForgeClientInstallTask>("installNeoForgeClient") {
        description = "Installs NeoForge $neoForgeRelease's client with its own installer, for the patched game classes."
        neoForgeVersion = neoForgeRelease
        // The installer Plexus Mod Loader itself checks for 26.3 (plexus-bridge-forge, neoforge-releases.properties).
        installerSha1 = "088eb0a44f7644ad86fd65a35f30e1c9ad27723d"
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

// The three modules' adapters in one jar, packed into plexus-bridge-forge, whose NeoForge host defines it among NeoForge's loader libraries.
tasks.jar {
    from(adapters262.elements.map { jars -> jars.map { zipTree(it) } }) { exclude("META-INF/MANIFEST.MF", "META-INF/LICENSE*", "META-INF/THIRD_PARTY_NOTICES*") }
    from(adapters261.elements.map { jars -> jars.map { zipTree(it) } }) { exclude("META-INF/**") }
    archiveFileName = "forge-adapters.jar"
    manifest { attributes("Automatic-Module-Name" to "dev.plexusmodloader.forge.adapters") }
}
configurations.consumable("forgeAdapterElements") {
    outgoing.artifact(tasks.jar)
}
