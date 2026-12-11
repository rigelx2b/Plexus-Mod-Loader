plugins {
    id("plexus.java-conventions")
    id("plexus.minecraft-compile")
}

description = "Forge on NeoForge test mod: reads Forge's ModList, its loading mod list and ModLoadingContext in its constructor and in common setup, as Forge mods do."

dependencies {
    // Forge's API comes from Forge's own files at run time (ADR-0051); the jar holds only the mod.
    compileOnly(variantOf(libs.forge.universal) { classifier("universal") }) { isTransitive = false }
    compileOnly(libs.forge.fmlcore) { isTransitive = false }
    compileOnly(libs.forge.javafmllanguage) { isTransitive = false }
    compileOnly(libs.forge.eventbus) { isTransitive = false }
    compileOnly(libs.forge.forgespi) { isTransitive = false }
    // ADR-0051 38: Forge's loading mod list and its records of the mod files.
    compileOnly(libs.forge.fmlloader) { isTransitive = false }
    compileOnly(libs.asm)
    compileOnly(libs.maven.artifact)
}

// The game jar references JetBrains annotations that are not on the class path (classfile lint, -Werror).
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:-classfile")
}
