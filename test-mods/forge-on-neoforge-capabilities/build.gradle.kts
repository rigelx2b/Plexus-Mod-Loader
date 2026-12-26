plugins {
    id("plexus.java-conventions")
    id("plexus.minecraft-compile")
}

description = "Forge on NeoForge test mod: Forge block entity capabilities both ways, and Forge biome and loot modifiers (ADR-0051 169, 170)."

dependencies {
    // Forge's API comes from Forge's own files at run time (ADR-0051); the jar holds only the mod.
    compileOnly(variantOf(libs.forge.universal) { classifier("universal") }) { isTransitive = false }
    compileOnly(libs.forge.fmlcore) { isTransitive = false }
    compileOnly(libs.forge.javafmllanguage) { isTransitive = false }
    compileOnly(libs.forge.eventbus) { isTransitive = false }
    // Totals asks as a NeoForge mod does, in NeoForge's transactions.
    compileOnly(variantOf(libs.neoforge.universal) { classifier("universal") }) { isTransitive = false }
}

// These classes call and override BlockEntity.getCapability, which only Forge's patched game has: they are compiled against
// a stand-in BlockEntity (src/stubs, never packed), as forge-on-neoforge-events' EntityCapabilities is.
val stubs: SourceSet by sourceSets.creating { compileClasspath += sourceSets.main.get().compileClasspath }
val capabilities: SourceSet by sourceSets.creating {
    compileClasspath += stubs.output + sourceSets.main.get().compileClasspath
}
sourceSets.main { compileClasspath += capabilities.output }
tasks.jar { from(capabilities.output) }

// The game jar references JetBrains annotations that are not on the class path (classfile lint, -Werror).
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:-classfile")
}
