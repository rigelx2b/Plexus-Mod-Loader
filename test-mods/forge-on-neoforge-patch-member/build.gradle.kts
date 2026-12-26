plugins {
    id("plexus.java-conventions")
}

description = "Forge on NeoForge test mod: calls Entity.canUpdate(), a member only MinecraftForge's patches add, directly and through its own Entity subclass, so the link check leaves it out on NeoForge."

dependencies {
    // Forge's API comes from Forge's own files at run time (ADR-0051); the jar holds only the mod.
    compileOnly(libs.forge.fmlcore) { isTransitive = false }
    compileOnly(libs.forge.javafmllanguage) { isTransitive = false }
    compileOnly(libs.forge.eventbus) { isTransitive = false }
    compileOnly(libs.slf4j.api)
}

// Stand-ins for the Minecraft classes of Forge's patched game the mod uses (Entity with Forge's canUpdate()); never
// packaged. The vanilla game classes are not on the class path: they lack canUpdate().
val stubs = sourceSets.create("stubs")
sourceSets.main {
    compileClasspath += stubs.output
}
