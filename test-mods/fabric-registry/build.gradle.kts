plugins {
    id("plexus.java-conventions")
    id("plexus.minecraft-compile")
}

description = "Fabric mod that registers an item from onInitialize and changes a class NeoForge and Forge patch with Mixin."

dependencies {
    compileOnly(libs.fabric.loader) { isTransitive = false }
    // Mixin comes from Plexus Mod Loader's class path at run time, as from Fabric Loader's.
    compileOnly(libs.sponge.mixin) { isTransitive = false }
}

// The game jar references JetBrains annotations that are not on the class path; javac warns about
// every use (classfile lint), which -Werror would turn into errors.
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:-classfile")
}
