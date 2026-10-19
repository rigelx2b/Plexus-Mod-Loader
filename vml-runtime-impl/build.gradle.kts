plugins {
    id("vml.java-conventions")
}

description = "VML runtime: discovery, metadata validation, dependency resolution, game class loading, lifecycle."

dependencies {
    api(project(":vml-lifecycle-api"))
    api(project(":vml-version-adapter-api"))
    implementation(project(":vml-mod-metadata"))
    implementation(project(":vml-transform-engine"))
    implementation(project(":vml-system-registry"))
    implementation(project(":vml-bridge-api"))
    implementation(libs.slf4j.api)
    implementation(libs.gson)

    testImplementation(libs.asm)
}

tasks.processResources {
    val runtimeVersion = project.version.toString()
    inputs.property("runtimeVersion", runtimeVersion)
    filesMatching("dev/voidmodloader/runtime/vml-runtime.properties") {
        expand("runtimeVersion" to runtimeVersion)
    }
}
