plugins {
    id("plexus.java-conventions")
    id("plexus.minecraft-compile")
}

description = "NeoForge driver of Chunky on the game test server: runs Chunky's commands once the server has started and keeps the server running until Chunky's task is done."

dependencies {
    // NeoForge's API and Mixin come from NeoForge's own files at run time (ADR-0026); Chunky is read by reflection.
    compileOnly(variantOf(libs.neoforge.universal) { classifier("universal") }) { isTransitive = false }
    compileOnly(libs.neoforge.fml.loader) { isTransitive = false }
    compileOnly(libs.neoforge.bus) { isTransitive = false }
    compileOnly(variantOf(libs.neoforge.mergetool.api) { classifier("api") }) { isTransitive = false }
    compileOnly(libs.sponge.mixin) { isTransitive = false }
}

// The game jar references JetBrains annotations that are not on the class path; javac warns about
// every use (classfile lint), which -Werror would turn into errors.
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:-classfile")
}
