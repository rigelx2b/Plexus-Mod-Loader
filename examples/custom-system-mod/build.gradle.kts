plugins {
    id("plexus.java-conventions")
}

description = "Replaces the plexus:game_brand system to demonstrate system replacement (Phase 2)."

dependencies {
    compileOnly(project(":plexus-system-api"))
}
