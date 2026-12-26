plugins {
    id("plexus.java-conventions")
}

description = "NeoForge mod for FML 4 (NeoForge 20.4 and 21.1): @Mod and a constructor that logs; no Minecraft or NeoForge API."

dependencies {
    // FML's own classes at run time (ADR-0043); the jar holds only the mod.
    compileOnly(libs.neoforge.fml4.loader) { isTransitive = false }
    compileOnly(variantOf(libs.neoforge.mergetool.api) { classifier("api") }) { isTransitive = false }
    compileOnly(libs.slf4j.api)
}