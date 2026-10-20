plugins {
    id("poly.java-conventions")
}

description = "Service interface for loader compatibility bridges and the shared compatibility vocabulary."

dependencies {
    api(project(":poly-runtime-api"))
}
