plugins {
    id("plexus.java-conventions")
}

description = "Declares class transformations and an access widening in plexus.mod.json to demonstrate mod-owned transforms."

dependencies {
    compileOnly(libs.slf4j.api)
}

// plexus.mod.json is written for 26.x, where the clock class that tickServer calls is net/minecraft/util/Util
// (also in 1.21.11). In the experimental versions 1.20.1, 1.20.4 and 1.21.1 (ADR-0019) it is net/minecraft/Util:
// javap on each remapped server jar shows MinecraftServer.tickServer(BooleanSupplier) calls Util.getNanos()J first,
// at offset 0, as in 26.x. The jar built for one of those runs names that owner, so the rule's target exists there;
// the source and the version-independent rule (descriptor, ordinal, onFailure) stay as they are.
val clockInRootPackage = setOf("1.20.1", "1.20.4", "1.21.1")
val runMinecraft = dev.plexusmodloader.devtools.gradle.minecraft.MinecraftVersions.of(project).selected(project)
if (runMinecraft in clockInRootPackage) {
    tasks.named<ProcessResources>("processResources") {
        inputs.property("plexusClockOwnerFor", runMinecraft)
        filesMatching("plexus.mod.json") {
            filter { line -> line.replace("\"net/minecraft/util/Util\"", "\"net/minecraft/Util\"") }
        }
    }
}
