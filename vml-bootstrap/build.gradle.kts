plugins {
    id("vml.java-conventions")
    id("vml.minecraft-dev")
}

description = "VML launcher entry point and Minecraft development run tasks."

dependencies {
    implementation(project(":vml-runtime-impl"))
    runtimeOnly(project(":vml-version-adapter-v26_2"))
    runtimeOnly(project(":vml-bridge-fabric"))
    runtimeOnly(project(":vml-bridge-forge"))
    implementation(libs.slf4j.api)

    vmlDevMod(project(":examples:minimal-native-mod"))
    vmlDevMod(project(":examples:custom-system-mod"))
    vmlDevMod(project(":examples:transform-demo-mod"))
    vmlDevMod(project(":test-mods:fabric-entrypoint-only"))
}

tasks.named<dev.voidmodloader.devtools.gradle.minecraft.VerifiedGameRunTask>("serverBootSmokeTest") {
    expectedOutput.addAll(
        "[VML] Phase BOOTSTRAP",
        "[VML] Minecraft 26.2 (DEDICATED_SERVER) via adapter minecraft-26.2",
        "[VML] Phase DISCOVERY: 4 mod file(s)",
        "[VML] Fabric mod fabric_hello 1.0.0 (fabric-entrypoint-only-0.1.0-alpha.1.jar): EXPERIMENTAL - loaded through the Fabric bridge",
        "[fabric_hello] Fabric main entrypoint ran (loaded by vml-game)",
        "[VML] Loaded mod custom_system_mod 0.1.0",
        "[VML] Loaded mod minimal_native_mod 0.1.0",
        "[VML] Phase CONFLICT_RESOLUTION: 1 system(s), 1 replacement(s)",
        "[VML] System vml:game_brand: com.example.vml.brand.ExampleBrandProvider from custom_system_mod",
        "[VML] Startup report:",
        "[VML] Transformation plan: 4 rule(s) accepted, 0 rejected (1 from mods)",
        "[minimal_native_mod] Hello from minimal_native_mod 0.1.0 on DEDICATED_SERVER",
        "[VML] Phase GAME_LAUNCH: net.minecraft.server.Main",
        "You need to agree to the EULA in order to run the server",
        "[VML] Phase SHUTDOWN: 2 task(s)",
        "[minimal_native_mod] Shutdown task ran",
    )
}

tasks.named<dev.voidmodloader.devtools.gradle.minecraft.VerifiedGameRunTask>("worldCreateSaveTest") {
    expectedOutput.addAll(
        "[VML] Minecraft 26.2 (DEDICATED_SERVER) via adapter minecraft-26.2, launch target game_test_server",
        "[VML] Loaded mod minimal_native_mod 0.1.0",
        "[VML] Phase GAME_LAUNCH: net.minecraft.gametest.Main",
        "[VML] Transformed net/minecraft/server/MinecraftServer with [vml:server_brand, vml:server_tick_events, vml:server_stopping_event]",
        "[VML] System vml:game_brand: com.example.vml.brand.ExampleBrandProvider from custom_system_mod",
        "[VML] Transformed net/minecraft/world/level/storage/LevelStorageSource with [transform_demo_mod:storage_format_name]",
        "[minimal_native_mod] Server started (dedicated=false, tick=0, players=0)",
        "All 1 required tests passed",
        "[minimal_native_mod] Server stopping after",
        "ThreadedAnvilChunkStorage: All dimensions are saved",
        "[minimal_native_mod] Shutdown task ran",
    )
    expectedFiles.addAll(
        ".vml/startup-report.json",
        ".vml/transformation-report.json",
        "universe/gametestworld/data/minecraft/world_gen_settings.dat",
        "universe/gametestworld/dimensions/minecraft/overworld/region",
    )
}

tasks.named<dev.voidmodloader.devtools.gradle.minecraft.ClientWorldReloadTask>("clientWorldReloadTest") {
    expectedOutput.addAll(
        "[VML] Phase GAME_LAUNCH: net.minecraft.client.main.Main",
        "[minimal_native_mod] Client entrypoint called",
        "[VML] vml:game_brand reported 'vml/example' to Minecraft (CLIENT)",
        "[fabric_hello] Fabric client entrypoint ran",
        "[minimal_native_mod] Server started (dedicated=false",
        "VmlDev joined the game",
    )
}

// Mixed-loader matrix (design doc §15.4) and regression scenarios, each on a fresh game test server.
fun modJars(vararg projects: String): FileCollection =
    configurations.detachedConfiguration(*projects.map { dependencies.project(mapOf("path" to it)) }.toTypedArray())
        .apply {
            isTransitive = false
            attributes {
                attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
                attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
                attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
            }
        }

val scenarios = extensions.getByType<dev.voidmodloader.devtools.gradle.minecraft.GameTestScenarios>()
val native = ":examples:minimal-native-mod"
val fabric = ":test-mods:fabric-entrypoint-only"
val neoforge = ":test-mods:neoforge-blocked"
val nativeHello = "[minimal_native_mod] Hello from minimal_native_mod 0.1.0 on DEDICATED_SERVER"
val fabricHello = "[fabric_hello] Fabric main entrypoint ran (loaded by vml-game)"
val neoforgeBlocked = "[VML] NeoForge mod blocked_example 1.0.0 (neoforge-blocked-0.1.0-alpha.1.jar): BLOCKED - NOT loaded"

val matrix = listOf(
    scenarios.gameTest("matrixNativeOnly", modJars(native)) { expectedOutput.add(nativeHello) },
    scenarios.gameTest("matrixFabricOnly", modJars(fabric)) { expectedOutput.add(fabricHello) },
    scenarios.gameTest("matrixNeoForgeOnly", modJars(neoforge)) { expectedOutput.add(neoforgeBlocked) },
    scenarios.gameTest("matrixNativeFabric", modJars(native, fabric)) { expectedOutput.addAll(nativeHello, fabricHello) },
    scenarios.gameTest("matrixNativeFabricNeoForge", modJars(native, fabric, neoforge)) {
        expectedOutput.addAll(nativeHello, fabricHello, neoforgeBlocked)
    },
    scenarios.gameTest("regressionTransformConflict", modJars(native, ":test-mods:transform-conflict")) {
        expectedOutput.addAll(
            "[VML] Rejected transformation: VML-TRANSFORM-004 rule=vml:server_brand",
            "[VML] Rejected transformation: VML-TRANSFORM-004 rule=transform_conflict:server_brand",
            nativeHello,
        )
    },
)

tasks.register("compatibilityMatrix") {
    group = "verification"
    description = "Runs every mixed-loader and regression scenario on the game test server."
    dependsOn(matrix)
}
