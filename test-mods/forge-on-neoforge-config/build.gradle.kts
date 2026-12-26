plugins {
    id("plexus.java-conventions")
    id("plexus.minecraft-compile")
}

description = "Forge on NeoForge test mod: a COMMON and a SERVER config built with Forge's ForgeConfigSpec and registered on the mod's context, read before and after Forge's config tracker loads them, and a NeoForge config registered as through Forge Config API Port."

dependencies {
    // Forge's API comes from Forge's own files at run time (ADR-0051); the jar holds only the mod.
    compileOnly(variantOf(libs.forge.universal) { classifier("universal") }) { isTransitive = false }
    compileOnly(libs.forge.fmlcore) { isTransitive = false }
    compileOnly(libs.forge.fmlloader) { isTransitive = false }
    compileOnly(libs.forge.javafmllanguage) { isTransitive = false }
    compileOnly(libs.forge.eventbus) { isTransitive = false }
    compileOnly(libs.forge.forgespi) { isTransitive = false }
    compileOnly(libs.forge.mergetool.api) { isTransitive = false }
    // ForgeConfigSpec extends night-config's config types (Forge's own release; NeoForge's is in the game at run time).
    compileOnly(libs.night.config.core) { isTransitive = false }
    // NeoForge's ModConfigSpec, which Forge mods register through Forge Config API Port (ADR-0051 M5).
    compileOnly(variantOf(libs.neoforge.universal) { classifier("universal") }) { isTransitive = false }
    compileOnly(libs.neoforge.fml.loader) { isTransitive = false }
}

// The game jar references JetBrains annotations that are not on the class path (classfile lint, -Werror).
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:-classfile")
}
