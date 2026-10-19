plugins {
    id("vml.java-conventions")
}

description = "Public Native gameplay API: content, world and entity views, commands, networking, client, and game tests."

dependencies {
    api(project(":vml-runtime-api"))
    api(project(":vml-event-api"))
}
