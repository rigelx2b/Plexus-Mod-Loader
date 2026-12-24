plugins {
    id("plexus.java-conventions")
}

description = "Plexus Mod that reads data files on reload and sends nothing over the connection."

dependencies {
    compileOnly(project(":plexus-lifecycle-api"))
    compileOnly(libs.slf4j.api)
}
