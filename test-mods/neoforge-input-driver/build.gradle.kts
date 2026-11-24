plugins {
    id("plexus.java-conventions")
    id("plexus.minecraft-compile")
}

description = "NeoForge client driver of forge-on-neoforge-input: posts NeoForge's screen and input events once the player is in the world (Forge on NeoForge, ADR-0051 29)."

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
