plugins {
    id("poly.java-conventions")
}

description = "Fabric mod that calls FabricLoader.getGameInstance(), which PolyLoader does not provide; the link check must block it."

dependencies {
    compileOnly(libs.fabric.loader) { isTransitive = false }
}
