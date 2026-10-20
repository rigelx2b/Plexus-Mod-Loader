// Generates the API reference pages of the docs site from the public API's Javadoc:
//   ./gradlew apiReference   ->   site/docs/api-reference/<package>.md
// A build tool only; not published and not part of PolyLoader.
plugins {
    java
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(libs.versions.java.get().toInt())
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

// The modules mods compile against.
val apiModules = listOf("poly-runtime-api", "poly-system-api", "poly-event-api", "poly-game-api", "poly-lifecycle-api")

tasks.register<JavaExec>("apiReference") {
    group = "documentation"
    description = "Writes site/docs/api-reference/ from the public API's Javadoc."
    val output = rootProject.layout.projectDirectory.dir("site/docs/api-reference")
    val sources = apiModules.map { rootProject.layout.projectDirectory.dir("$it/src/main/java") }
    inputs.files(sources)
    outputs.dir(output)
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "dev.polyloader.tools.apireference.ApiReferenceMain"
    args(listOf(output.asFile.path) + sources.map { it.asFile.path })
    javaLauncher = javaToolchains.launcherFor(java.toolchain)
}
