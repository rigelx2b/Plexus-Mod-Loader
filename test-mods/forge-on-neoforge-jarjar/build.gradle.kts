plugins {
    id("plexus.java-conventions")
    id("plexus.minecraft-compile")
}

description = "Forge on NeoForge ADR-0051 30 test mod: nests a plain library with Forge's jar-in-jar (META-INF/jarjar) and calls it when constructed."

// The nested library: its own source set and jar, with no mods.toml, which the mod's jar carries at META-INF/jarjar/.
val library = sourceSets.create("library")
val libraryJar = tasks.register<Jar>("libraryJar") {
    archiveBaseName.set("forge-on-neoforge-jarjar-library")
    archiveVersion.set("1.0.0")
    from(library.output)
}

dependencies {
    // Forge's API comes from Forge's own files at run time (ADR-0051); the jar holds only the mod.
    compileOnly(variantOf(libs.forge.universal) { classifier("universal") }) { isTransitive = false }
    compileOnly(libs.forge.fmlcore) { isTransitive = false }
    compileOnly(libs.forge.javafmllanguage) { isTransitive = false }
    compileOnly(libs.forge.eventbus) { isTransitive = false }
    compileOnly(library.output)
}

val metadata = layout.buildDirectory.file("jarjar/metadata.json")
val writeMetadata = tasks.register("jarJarMetadata") {
    outputs.file(metadata)
    doLast {
        metadata.get().asFile.writeText(
            """
            {
              "jars": [
                {
                  "identifier": {"group": "com.example", "artifact": "forge-on-neoforge-jarjar-library"},
                  "version": {"range": "[1.0.0,)", "artifactVersion": "1.0.0"},
                  "path": "META-INF/jarjar/forge-on-neoforge-jarjar-library-1.0.0.jar",
                  "isObfuscated": false
                }
              ]
            }
            """.trimIndent(),
        )
    }
}

tasks.jar {
    dependsOn(libraryJar, writeMetadata)
    into("META-INF/jarjar") {
        from(libraryJar)
        from(metadata)
    }
}

// The game jar references JetBrains annotations that are not on the class path (classfile lint, -Werror).
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:-classfile")
}
