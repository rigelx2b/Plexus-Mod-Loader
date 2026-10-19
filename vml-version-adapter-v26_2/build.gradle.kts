plugins {
    id("vml.java-conventions")
}

description = "Version adapter for Minecraft 26.2: launch targets and built-in transformation rules."

dependencies {
    implementation(project(":vml-version-adapter-api"))
    implementation(libs.slf4j.api)
    // The game layer is found on VML's class path at launch (ADR-0010); publishing it as a runtime
    // dependency puts it on every VML class path that includes this adapter.
    runtimeOnly(project(":vml-game-v26_2"))
}
