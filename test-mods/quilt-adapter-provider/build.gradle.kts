plugins {
    id("plexus.java-conventions")
}

description = "Quilt mod that provides the language adapter 'quilt_test' (quilt_loader.language_adapters)."

dependencies {
    compileOnly(libs.fabric.loader) { isTransitive = false }
    compileOnly(libs.quilt.loader) { isTransitive = false }
}
