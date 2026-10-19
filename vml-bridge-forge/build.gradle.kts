plugins {
    id("vml.java-conventions")
}

description = "NeoForge and MinecraftForge bridges: mod metadata analysis and compatibility diagnosis."

dependencies {
    implementation(project(":vml-bridge-api"))
    implementation(libs.tomlj)
}
