plugins {
    id("plexus.java-conventions")
}

description = "Native API showcase: a block, items, data and assets, a command, a network channel, events, client key binding and HUD layer, and in-game tests."

dependencies {
    compileOnly(project(":plexus-lifecycle-api"))
    compileOnly(libs.slf4j.api)
}

tasks.named<ProcessResources>("processResources") {
    // The root build adds plexus-bootstrap/compat/legacy-showcase-data/<version> over these files on some versions. Its
    // pack.mcmeta lists no overlays, and this mod's does: 1.21.1 would lose its shaders and post effect.
    filesMatching("pack.mcmeta") {
        if (!file.startsWith(projectDir)) {
            exclude()
        }
    }
}
