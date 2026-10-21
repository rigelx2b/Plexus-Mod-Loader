plugins {
    id("poly.java-conventions")
}

description = "Fabric mod that calls FabricLoader.getInstance(); the link check must block it."

dependencies {
    compileOnly(libs.fabric.loader) { isTransitive = false }
}
