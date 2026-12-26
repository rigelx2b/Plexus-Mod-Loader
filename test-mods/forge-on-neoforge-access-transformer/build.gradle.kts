plugins {
    id("plexus.java-conventions")
    id("plexus.minecraft-compile")
}

description = "Forge on NeoForge test mod: an access transformer (META-INF/accesstransformer.cfg) that widens members of game classes, and a constructor that reads their access by reflection."

dependencies {
    // Forge's API comes from Forge's own files at run time (ADR-0051); the jar holds only the mod.
    compileOnly(libs.forge.fmlcore) { isTransitive = false }
    compileOnly(libs.forge.javafmllanguage) { isTransitive = false }
    compileOnly(libs.forge.eventbus) { isTransitive = false }
}

// The game jar references JetBrains annotations that are not on the class path (classfile lint, -Werror).
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:-classfile")
}
