plugins {
    id("vml.java-conventions")
    id("vml.minecraft-compile")
}

description = "Game layer for Minecraft 26.2: implements the Native API with game classes; loaded by the game class loader."

dependencies {
    implementation(project(":vml-version-adapter-api"))
    implementation(libs.slf4j.api)
}

// The game jar references JetBrains annotations that are not on the class path; javac warns about
// every use (classfile lint), which -Werror would turn into errors.
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:-classfile")
}
