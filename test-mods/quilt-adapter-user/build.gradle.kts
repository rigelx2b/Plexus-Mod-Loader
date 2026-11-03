plugins {
    id("plexus.java-conventions")
}

description = "Quilt mod whose main entrypoint is created by the 'quilt_test' language adapter."

dependencies {
    compileOnly(libs.fabric.loader) { isTransitive = false }
    compileOnly(libs.quilt.loader) { isTransitive = false }
    compileOnly(libs.slf4j.api)
}
