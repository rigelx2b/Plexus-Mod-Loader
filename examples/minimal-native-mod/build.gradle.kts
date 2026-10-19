plugins {
    id("vml.java-conventions")
}

description = "Smallest VML Native mod: void.mod.json plus a common and a client entrypoint."

dependencies {
    compileOnly(project(":vml-lifecycle-api"))
    compileOnly(libs.slf4j.api)
}
