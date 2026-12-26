plugins {
    id("plexus.java-conventions")
}

description = "Replaces the plexus:game_brand system to demonstrate system replacement and extension."

dependencies {
    compileOnly(project(":plexus-system-api"))
    compileOnly(libs.slf4j.api)
}
