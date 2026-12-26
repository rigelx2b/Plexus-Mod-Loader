plugins {
    id("plexus.java-conventions")
    id("plexus.minecraft-compile")
}

description = "Forge on NeoForge test mod: a Mixin configuration (manifest MixinConfigs) that changes a class of one of the game's libraries (Brigadier's CommandDispatcher), as No Chat Reports does with authlib."

dependencies {
    // Forge's API and Mixin come from Forge's own files at run time (ADR-0021, ADR-0051); the jar holds only the mod.
    compileOnly(libs.forge.fmlcore) { isTransitive = false }
    compileOnly(libs.forge.javafmllanguage) { isTransitive = false }
    compileOnly(libs.forge.eventbus) { isTransitive = false }
    compileOnly(libs.sponge.mixin) { isTransitive = false }
}

tasks.jar {
    manifest { attributes("MixinConfigs" to "forge_on_neoforge_library_mixin.mixins.json") }
}

// The game jar references JetBrains annotations that are not on the class path; javac warns about
// every use (classfile lint), which -Werror would turn into errors.
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:-classfile")
}
