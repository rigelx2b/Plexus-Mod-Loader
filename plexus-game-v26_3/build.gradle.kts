plugins {
    id("plexus.java-conventions")
    id("plexus.minecraft-compile")
}

description = "Game layer for Minecraft 26.3: implements the Native API with game classes; loaded by the game class loader."

dependencies {
    implementation(project(":plexus-version-adapter-api"))
    // ForeignPayloads: a host loader's view of its own custom payloads (ADR-0026 40).
    implementation(project(":plexus-bridge-api"))
    implementation(libs.slf4j.api)
    // BuiltInRulesTest plans and applies the adapter's rules to the real game classes on the test class
    // path, so client-only rules are checked without starting a client.
    testImplementation(project(":plexus-version-adapter-v26_3"))
    testImplementation(project(":plexus-transform-engine"))
    testImplementation(libs.asm.tree)
    testImplementation(libs.asm.util)
}

// The game jar references JetBrains annotations that are not on the class path; javac warns about
// every use (classfile lint), which -Werror would turn into errors.
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:-classfile")
}

// Game classes log to logs/ under the working directory; keep that out of the source tree.
tasks.withType<Test>().configureEach {
    val testRun = layout.buildDirectory.dir("test-run")
    doFirst { testRun.get().asFile.mkdirs() }
    workingDir = testRun.get().asFile
}

// BuiltInRulesTest also lists the built-in rules NeoForge's patch turns off, given the game jars NeoForge's installer
// patched (-PneoForgePatchedClient=<minecraft-client-patched-<version>.jar>, -PneoForgePatchedServer=<...server...>).
tasks.test {
    for (name in listOf("neoForgePatchedClient", "neoForgePatchedServer")) {
        providers.gradleProperty(name).orNull?.let { systemProperty("plexus.$name", it) }
    }
}

// ModShaderSourcesTest compiles the example mod's shaders with the game's own GLSL compiler, so a shader that 26.3
// cannot compile shows here instead of only in a game window.
tasks.test {
    val exampleResources = rootProject.layout.projectDirectory.dir("examples/native-showcase-mod/src/main/resources")
    // The public source has no examples/; the test is skipped there.
    if (exampleResources.asFile.isDirectory) {
        inputs.dir(exampleResources).withPropertyName("exampleResources").withPathSensitivity(PathSensitivity.RELATIVE)
    }
    systemProperty("plexus.exampleResources", exampleResources.asFile.absolutePath)
}

// Release verification (docs/RELEASE_AND_DEPLOY.md): realJarTests runs `test` only with both patched jars, so the
// NeoForge part of BuiltInRulesTest is not skipped.
val realJarTests = tasks.register("realJarTests") {
    group = "verification"
    description = "Runs BuiltInRulesTest against the game jars NeoForge's installer patched (release verification)."
    dependsOn(tasks.test)
}
gradle.taskGraph.whenReady {
    if (hasTask(realJarTests.get())) {
        val missing = listOf("neoForgePatchedClient", "neoForgePatchedServer").filter { !providers.gradleProperty(it).isPresent }
        if (missing.isNotEmpty()) {
            throw GradleException("realJarTests needs ${missing.joinToString { "-P$it" }} (docs/RELEASE_AND_DEPLOY.md)")
        }
    }
}
