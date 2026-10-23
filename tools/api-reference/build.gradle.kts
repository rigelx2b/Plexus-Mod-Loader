// Generates the API reference pages of the docs site from the public API's Javadoc:
//   ./gradlew apiReference   ->   site/docs/api-reference/<package>.md (English, the site's default)
//                                 site/i18n/ko/docusaurus-plugin-content-docs/current/api-reference/ (Korean)
// The Javadoc text is English in both; only the surrounding words differ.
// A build tool only; not published and not part of Poly Mod Loader.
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
    val site = rootProject.layout.projectDirectory.dir("site")
    val localeOutputs = mapOf(
        "en" to site.dir("docs/api-reference"),
        "ko" to site.dir("i18n/ko/docusaurus-plugin-content-docs/current/api-reference"),
    )
    val sources = apiModules.map { rootProject.layout.projectDirectory.dir("$it/src/main/java") }
    inputs.files(sources)
    localeOutputs.values.forEach { outputs.dir(it) }
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "dev.polymodloader.tools.apireference.ApiReferenceMain"
    args(localeOutputs.map { (locale, dir) -> "$locale=${dir.asFile.path}" } + sources.map { it.asFile.path })
    javaLauncher = javaToolchains.launcherFor(java.toolchain)
}
