plugins {
    id("plexus.java-conventions")
}

description = "Forge on NeoForge test mod: requires forge-on-neoforge-patch-member, so it is left out with it when the link check leaves that mod out."

dependencies {
    compileOnly(libs.forge.fmlcore) { isTransitive = false }
    compileOnly(libs.forge.javafmllanguage) { isTransitive = false }
    compileOnly(libs.slf4j.api)
}
