plugins {
    id("vml.java-conventions")
}

description = "Fabric mod that only uses entrypoints; loaded through the VML Fabric bridge in tests."

dependencies {
    compileOnly(libs.fabric.loader) { isTransitive = false }
    compileOnly(libs.slf4j.api)
}
