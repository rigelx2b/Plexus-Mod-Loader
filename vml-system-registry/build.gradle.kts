plugins {
    id("vml.java-conventions")
}

description = "System registry: built-in system definitions, default providers, replacement resolution, and conflicts."

dependencies {
    api(project(":vml-system-api"))
    implementation(project(":vml-mod-metadata"))
}
