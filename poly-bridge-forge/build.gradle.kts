plugins {
    id("poly.java-conventions")
}

description = "NeoForge and MinecraftForge bridges: mod metadata analysis and compatibility diagnosis."

dependencies {
    implementation(project(":poly-bridge-api"))
    implementation(libs.tomlj)
}
