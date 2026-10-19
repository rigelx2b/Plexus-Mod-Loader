plugins {
    id("vml.java-conventions")
}

description = "Version adapter for Minecraft 26.2: launch targets and built-in transformation rules."

dependencies {
    implementation(project(":vml-version-adapter-api"))
    implementation(libs.slf4j.api)
}
