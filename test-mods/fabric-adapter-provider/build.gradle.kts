plugins {
    id("plexus.java-conventions")
}

description = "Fabric mod that provides the language adapter 'plexus_test' (languageAdapters)."

dependencies {
    compileOnly(libs.fabric.loader) { isTransitive = false }
}
