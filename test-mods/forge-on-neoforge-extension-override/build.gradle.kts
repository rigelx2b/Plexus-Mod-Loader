plugins {
    id("plexus.java-conventions")
    id("plexus.minecraft-compile")
}

description = "Forge on NeoForge F-N5 test mod: an item overriding a Forge extension method that NeoForge's IItemExtension has with the same signature (getEntityLifespan), which NeoForge's game calls."


dependencies {
    // Forge's API comes from Forge's own files at run time (ADR-0051); the jar holds only the mod.
    compileOnly(variantOf(libs.forge.universal) { classifier("universal") }) { isTransitive = false }
    compileOnly(libs.forge.fmlcore) { isTransitive = false }
    compileOnly(libs.forge.javafmllanguage) { isTransitive = false }
    compileOnly(libs.forge.eventbus) { isTransitive = false }
}

// The game jar references JetBrains annotations that are not on the class path (classfile lint, -Werror).
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:-classfile")
}
