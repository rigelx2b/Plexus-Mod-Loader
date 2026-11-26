plugins {
    id("plexus.java-conventions")
    id("plexus.minecraft-compile")
}

description = "MinecraftForge test mod: gathers the Forge permission nodes and asks Forge's own default permission handler for the forge-on-neoforge-permission nodes, the reference for Forge on NeoForge's answers."

dependencies {
    // Forge's API comes from Forge's own files at run time (ADR-0051); the jar holds only the mod.
    compileOnly(variantOf(libs.forge.universal) { classifier("universal") }) { isTransitive = false }
    compileOnly(libs.forge.fmlcore) { isTransitive = false }
    compileOnly(libs.forge.javafmllanguage) { isTransitive = false }
    compileOnly(libs.forge.eventbus) { isTransitive = false }
    // The nodes it asks for are the probe's own.
    compileOnly(project(":test-mods:forge-on-neoforge-permission"))
}

// The game jar references JetBrains annotations that are not on the class path (classfile lint, -Werror).
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:-classfile")
}
