plugins {
    id("plexus.java-conventions")
    id("plexus.minecraft-compile")
}

description = "NeoForge test mod for the game test server: logs whether data that data-only mods add is in the game's registries once the server has started."

dependencies {
    // NeoForge's API comes from NeoForge's own files at run time (ADR-0026).
    compileOnly(variantOf(libs.neoforge.universal) { classifier("universal") }) { isTransitive = false }
    compileOnly(libs.neoforge.fml.loader) { isTransitive = false }
    compileOnly(libs.neoforge.bus) { isTransitive = false }
    compileOnly(variantOf(libs.neoforge.mergetool.api) { classifier("api") }) { isTransitive = false }
}

// The game jar references JetBrains annotations that are not on the class path; javac warns about
// every use (classfile lint), which -Werror would turn into errors.
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:-classfile")
}
