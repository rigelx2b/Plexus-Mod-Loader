plugins {
    id("plexus.java-conventions")
    id("plexus.minecraft-compile")
}

description = "Forge on NeoForge F-N3 test mod: Forge game and lifecycle events passed on from NeoForge's, and a cancelled EntityJoinLevelEvent."

dependencies {
    // Forge's API comes from Forge's own files at run time (ADR-0051); the jar holds only the mod.
    compileOnly(variantOf(libs.forge.universal) { classifier("universal") }) { isTransitive = false }
    compileOnly(libs.forge.fmlcore) { isTransitive = false }
    compileOnly(libs.forge.javafmllanguage) { isTransitive = false }
    compileOnly(libs.forge.eventbus) { isTransitive = false }
}

// EntityCapabilities calls Entity.getCapability, which only Forge's patched game has: that one class is compiled against a
// stand-in Entity (src/stubs, never packed), as forge-on-neoforge-patch-member's are.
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
