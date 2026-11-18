plugins {
    id("plexus.java-conventions")
}

description = "Forge on NeoForge test mod: a mixin that injects into Entity.canUpdate(), a method only MinecraftForge's patches add, so the link check's Mixin check leaves it out on NeoForge."

dependencies {
    // Forge's API and Mixin come from the host's files at run time (ADR-0051); the jar holds only the mod.
    compileOnly(libs.forge.fmlcore) { isTransitive = false }
    compileOnly(libs.forge.javafmllanguage) { isTransitive = false }
    compileOnly(libs.forge.eventbus) { isTransitive = false }
    compileOnly(libs.sponge.mixin) { isTransitive = false }
    compileOnly(libs.slf4j.api)
}

tasks.jar {
    manifest { attributes("MixinConfigs" to "forge_on_neoforge_patched_mixin.mixins.json") }
}
