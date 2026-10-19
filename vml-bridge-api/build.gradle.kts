plugins {
    id("vml.java-conventions")
}

description = "Service interface for loader compatibility bridges and the shared compatibility vocabulary."

dependencies {
    api(project(":vml-runtime-api"))
}
