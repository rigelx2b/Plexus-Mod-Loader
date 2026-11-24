plugins {
    id("plexus.java-conventions")
    id("plexus.minecraft-compile")
}

description = "Forge on NeoForge test mod (ADR-0051 26): a mixin's @ModifyConstant doubles the 16.0f of SoundEvent.getRange, and the mod logs the range it then gets."

dependencies {
    // Forge's API and Mixin come from the host's files at run time (ADR-0051); the jar holds only the mod.
    compileOnly(variantOf(libs.forge.universal) { classifier("universal") }) { isTransitive = false }
    compileOnly(libs.forge.fmlcore) { isTransitive = false }
    compileOnly(libs.forge.javafmllanguage) { isTransitive = false }
    compileOnly(libs.forge.eventbus) { isTransitive = false }
    compileOnly(libs.sponge.mixin) { isTransitive = false }
}

tasks.jar {
    manifest { attributes("MixinConfigs" to "forge_on_neoforge_constant.mixins.json") }
}

// The game jar references JetBrains annotations that are not on the class path (classfile lint, -Werror).
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:-classfile")
}
