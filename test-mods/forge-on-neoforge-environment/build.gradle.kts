plugins {
    id("plexus.java-conventions")
    id("plexus.minecraft-compile")
}

description = "Forge on NeoForge test mod: reads Forge's Dist, FMLEnvironment.dist, FMLLoader.getDist() and FMLLoader.getGamePath() in its constructor and in a mixin of Bootstrap.bootStrap, and loads a class with an @OnlyIn method for its side."

dependencies {
    // Forge's API and Mixin come from the host's files at run time (ADR-0051); the jar holds only the mod.
    compileOnly(libs.forge.fmlcore) { isTransitive = false }
    compileOnly(libs.forge.javafmllanguage) { isTransitive = false }
    compileOnly(libs.forge.eventbus) { isTransitive = false }
    compileOnly(libs.forge.fmlloader) { isTransitive = false }
    compileOnly(libs.forge.mergetool.api) { isTransitive = false }
    compileOnly(libs.sponge.mixin) { isTransitive = false }
}

tasks.jar {
    manifest { attributes("MixinConfigs" to "forge_on_neoforge_environment.mixins.json") }
}

// The game jar references JetBrains annotations that are not on the class path (classfile lint, -Werror).
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:-classfile")
}
