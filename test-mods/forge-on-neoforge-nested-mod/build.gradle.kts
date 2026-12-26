plugins {
    id("plexus.java-conventions")
    id("plexus.minecraft-compile")
}

description = "Forge on NeoForge ADR-0051 60 test mod: nests a Forge mod of its own with Forge's jar-in-jar (META-INF/jarjar); the nested mod reads Forge's default config folder and builds a channel with each side's version test when constructed."

// The nested mod: its own source set and jar, with its own mods.toml, which the mod's jar carries at META-INF/jarjar/.
val child = sourceSets.create("child") {
    // The game's classes, as the mod's own source set has them.
    compileClasspath += sourceSets.main.get().compileClasspath
}
val childJar = tasks.register<Jar>("childJar") {
    archiveBaseName.set("forge-on-neoforge-nested-child")
    archiveVersion.set("1.0.0")
    from(child.output)
}

dependencies {
    // Forge's API comes from Forge's own files at run time (ADR-0051); the jars hold only the mods.
    compileOnly(variantOf(libs.forge.universal) { classifier("universal") }) { isTransitive = false }
    compileOnly(libs.forge.fmlcore) { isTransitive = false }
    compileOnly(libs.forge.fmlloader) { isTransitive = false }
    compileOnly(libs.forge.javafmllanguage) { isTransitive = false }
    compileOnly(libs.forge.eventbus) { isTransitive = false }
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
                  "identifier": {"group": "com.example", "artifact": "forge-on-neoforge-nested-child"},
                  "version": {"range": "[1.0.0,)", "artifactVersion": "1.0.0"},
                  "path": "META-INF/jarjar/forge-on-neoforge-nested-child-1.0.0.jar",
                  "isObfuscated": false
                }
              ]
            }
            """.trimIndent(),
        )
    }
}

tasks.jar {
    dependsOn(childJar, writeMetadata)
    into("META-INF/jarjar") {
        from(childJar)
        from(metadata)
    }
}

// The game jar references JetBrains annotations that are not on the class path (classfile lint, -Werror).
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:-classfile")
}
