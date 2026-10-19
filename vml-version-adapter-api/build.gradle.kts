plugins {
    id("vml.java-conventions")
}

description = "Contract every Minecraft version adapter implements."

dependencies {
    api(project(":vml-runtime-api"))
    api(project(":vml-transform-api"))
    api(project(":vml-system-api"))
    api(project(":vml-event-api"))
    api(project(":vml-game-api"))
}
