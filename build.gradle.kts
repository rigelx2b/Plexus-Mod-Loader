// Shared configuration lives in build-logic convention plugins (poly.java-conventions, poly.minecraft-dev).
// The root project lists the supported Minecraft versions and adds new ones (ADR-0011), starts new
// mod projects from templates/poly-mod-template (newPolyMod), publishes the mod SDK for the website's
// Maven repository (publishSdk, ADR-0008), and builds the test mods for the version a build runs (below).
plugins {
    id("poly.minecraft-versions")
    id("poly.mod-template")
    id("poly.sdk-repository")
}

// The test mods and the transform example are written for Minecraft 26.2 and name it in their metadata
// (fabric.mod.json "~26.2", poly.mod.json "26.2" for exact transform targets). They are built for the
// version this build runs (-PpolyMinecraft, ADR-0011), so the verification tasks check every supported
// version with the same mods; the game members they use were checked with javap in each one. With the
// default version nothing changes.
val runMinecraft = dev.polymodloader.devtools.gradle.minecraft.MinecraftVersions.of(project).selected(project)
val writtenFor = Regex("""(?<![\d.])26\.2(?![\d.])""")
subprojects {
    if (path.startsWith(":test-mods:") || path == ":examples:transform-demo-mod") {
        plugins.withId("java") {
            tasks.named<ProcessResources>("processResources") {
                inputs.property("polyMinecraft", runMinecraft)
                filesMatching(listOf("fabric.mod.json", "poly.mod.json")) {
                    filter { line -> line.replace(writtenFor, runMinecraft) }
                }
            }
        }
    }
}
