plugins {
    id("poly.java-conventions")
    id("poly.minecraft-compile")
}

description = "Fabric API modules implemented on NeoForge 26.2's hooks (ADR-0031): run in place of the original modules next to NeoForge."

// Fabric API 0.161.0+26.2's module versions these jars stand in for (ADR-0031: same public API as that version).
val blockApiVersion = "3.1.0+poly.neoforge.26.2"

dependencies {
    compileOnly(libs.fabric.loader) { isTransitive = false }
    compileOnly(libs.sponge.mixin) { isTransitive = false }
    compileOnly(libs.mixinextras.common) { isTransitive = false }
    compileOnly(variantOf(libs.neoforge.universal) { classifier("universal") }) { isTransitive = false }
    compileOnly(libs.fabric.api.base) { isTransitive = false }
    compileOnly(libs.jspecify)
}

// The code calls what NeoForge's patch adds to the game (IBlockExtension's methods on Block, for example): it compiles
// against the server jar NeoForge's own installer patched, ahead of the vanilla jar. The installation is kept in
// Gradle's cache and reused while the installer is the same (network on first use).
val neoForgeRelease = libs.versions.neoforge.get()
val installNeoForgeServer =
    tasks.register<dev.polymodloader.devtools.gradle.minecraft.NeoForgeServerInstallTask>("installNeoForgeServer") {
        description = "Installs NeoForge $neoForgeRelease's server with its own installer, for the patched game classes."
        neoForgeVersion = neoForgeRelease
        // The installer Poly Mod Loader itself checks for 26.2 (poly-bridge-forge, neoforge-releases.properties).
        installerSha1 = "97205829a020fc9389f504a77f590b54157c8dde"
        javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
        serverDirectory.set(
            layout.dir(provider { gradle.gradleUserHomeDir.resolve("caches/poly-neoforge/$neoForgeRelease/server") }),
        )
    }
val patchedGame = files(installNeoForgeServer.map {
    it.serverDirectory.file(
        "libraries/net/neoforged/minecraft-server-patched/$neoForgeRelease/minecraft-server-patched-$neoForgeRelease.jar",
    )
}).builtBy(installNeoForgeServer)
sourceSets.main {
    compileClasspath = patchedGame + compileClasspath
}

// The game jar references JetBrains annotations that are not on the class path; javac warns about every use (classfile
// lint), which -Werror would turn into errors.
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:-classfile")
}

tasks.jar {
    archiveBaseName = "fabric-block-api-v1"
    archiveVersion = blockApiVersion
}

// What Poly Mod Loader's Fabric bridge carries (HostModules in poly-runtime-impl): each jar under the host's key, and an
// index entry <host key>.<mod id> for it. The host key is HostModules.hostKey of the host's name ("NeoForge 26.2.0.93").
val hostKey = "neoforge-$neoForgeRelease"
val hostModuleIndex = tasks.register<WriteProperties>("hostModuleIndex") {
    destinationFile = layout.buildDirectory.file("host-module-index/META-INF/polymodloader/host-modules.properties")
    property(
        "$hostKey.fabric-block-api-v1",
        tasks.jar.flatMap { jar -> jar.archiveFileName.map { "META-INF/polymodloader/host-modules/$hostKey/$it" } },
    )
}
val hostModuleResources = tasks.register<Sync>("hostModuleResources") {
    into(layout.buildDirectory.dir("host-module-resources"))
    from(tasks.jar) { into("META-INF/polymodloader/host-modules/$hostKey") }
    from(hostModuleIndex.flatMap { it.destinationFile }) { into("META-INF/polymodloader") }
}
configurations.consumable("hostModuleElements") {
    outgoing.artifact(hostModuleResources)
}
