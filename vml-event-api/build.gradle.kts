plugins {
    id("vml.java-conventions")
}

description = "Public event API: typed event keys, listener registration, and server lifecycle events."

dependencies {
    api(project(":vml-runtime-api"))
}
