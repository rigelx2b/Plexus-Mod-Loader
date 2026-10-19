plugins {
    id("vml.java-conventions")
}

description = "Replaces the vml:game_brand system to demonstrate system replacement (Phase 2)."

dependencies {
    compileOnly(project(":vml-system-api"))
}
