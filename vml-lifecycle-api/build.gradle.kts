plugins {
    id("vml.java-conventions")
}

description = "Public mod lifecycle API: mod entrypoint interfaces and the context passed to them."

dependencies {
    api(project(":vml-runtime-api"))
    api(project(":vml-system-api"))
    api(project(":vml-event-api"))
    api(project(":vml-game-api"))
}
