plugins {
    id("vml.java-conventions")
    id("vml.minecraft-dev")
}

description = "VML launcher entry point and Minecraft development run tasks."

// Runs and checks use one Minecraft version: the default, or -PvmlMinecraft=<version> (ADR-0011).
val minecraft = extra["vmlMinecraftVersion"] as String
val minecraftVersions = dev.voidmodloader.devtools.gradle.minecraft.MinecraftVersions.of(project)
val gameLayer = dev.voidmodloader.devtools.gradle.minecraft.MinecraftVersions.gameLayerClass(minecraft)

dependencies {
    implementation(project(":vml-runtime-impl"))
    // The launcher carries every supported version's adapter and picks one by the game jar's version.
    for (version in minecraftVersions.supported) {
        runtimeOnly(project(":" + dev.voidmodloader.devtools.gradle.minecraft.MinecraftVersions.adapterModule(version)))
    }
    runtimeOnly(project(":vml-bridge-fabric"))
    runtimeOnly(project(":vml-bridge-forge"))
    implementation(libs.slf4j.api)

    vmlDevMod(project(":examples:minimal-native-mod"))
    vmlDevMod(project(":examples:custom-system-mod"))
    vmlDevMod(project(":examples:transform-demo-mod"))
    vmlDevMod(project(":examples:native-showcase-mod"))
    vmlDevMod(project(":test-mods:fabric-entrypoint-only"))
}

tasks.named<dev.voidmodloader.devtools.gradle.minecraft.VerifiedGameRunTask>("serverBootSmokeTest") {
    expectedOutput.addAll(
        "[VML] Phase BOOTSTRAP",
        "[VML] Minecraft $minecraft (DEDICATED_SERVER) via adapter minecraft-$minecraft",
        "[VML] Phase DISCOVERY: 5 mod file(s)",
        "[VML] Fabric mod fabric_hello 1.0.0 (fabric-entrypoint-only-0.1.0-alpha.1.jar): EXPERIMENTAL - loaded through the Fabric bridge",
        "[fabric_hello] Fabric main entrypoint ran (loaded by vml-game)",
        "[VML] Loaded mod custom_system_mod 0.1.0",
        "[VML] Loaded mod minimal_native_mod 0.1.0",
        "[VML] Phase CONFLICT_RESOLUTION: 1 system(s), 1 replacement(s)",
        "[VML] System vml:game_brand: com.example.vml.brand.ExampleBrandProvider from custom_system_mod",
        "[VML] Startup report:",
        "[VML] Transformation plan: 31 rule(s) accepted, 0 rejected (1 from mods)",
        "[VML] Native declarations: 6 block(s), 9 item(s), 3 entity type(s), 1 effect(s), 2 game rule(s), 1 sound(s), 1 command(s), 1 channel(s), 51 game test(s)",
        "[VML] Game layer $gameLayer started",
        "[minimal_native_mod] Hello from minimal_native_mod 0.1.0 on DEDICATED_SERVER",
        "[VML] Phase GAME_LAUNCH: net.minecraft.server.Main",
        "You need to agree to the EULA in order to run the server",
        "[VML] Phase SHUTDOWN: 2 task(s)",
        "[minimal_native_mod] Shutdown task ran",
    )
}

tasks.named<dev.voidmodloader.devtools.gradle.minecraft.VerifiedGameRunTask>("worldCreateSaveTest") {
    expectedOutput.addAll(
        "[VML] Minecraft $minecraft (DEDICATED_SERVER) via adapter minecraft-$minecraft, launch target game_test_server",
        "[VML] Loaded mod minimal_native_mod 0.1.0",
        "[VML] Phase GAME_LAUNCH: net.minecraft.gametest.Main",
        "[VML] Transformed net/minecraft/server/MinecraftServer with [vml:server_brand, vml:server_tick_events, vml:server_stopping_event, vml:worldgen_features]",
        "[VML] System vml:game_brand: com.example.vml.brand.ExampleBrandProvider from custom_system_mod",
        "[VML] Transformed net/minecraft/world/level/storage/LevelStorageSource with [transform_demo_mod:storage_format_name]",
        "[minimal_native_mod] Server started (dedicated=false, tick=0, players=0)",
        "[native_showcase] Overworld ready, load count 1",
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
    // The showcase leaves the world after its demo, so leaving is checked too.
    systemProperties.add("native_showcase.leaveAfterDemo=true")
    expectedOutput.addAll(
        "[VML] Phase GAME_LAUNCH: net.minecraft.client.main.Main",
        "[minimal_native_mod] Client entrypoint called",
        "[VML] vml:game_brand reported 'vml/example' to Minecraft (CLIENT)",
        "[fabric_hello] Fabric client entrypoint ran",
        "[minimal_native_mod] Server started (dedicated=false",
        "VmlDev joined the game",
        "[VML] Added 1 mod key binding(s) to the controls",
        "[VML] Registered 6 block(s) and 9 item(s) from mods",
        "[VML] Answered configuration exchange native_showcase:handshake",
        "[native_showcase] Handshake with VmlDev: showcase 0.1.0",
        "[VML] Configuration exchange native_showcase:handshake with VmlDev: answered, accepted",
        "[native_showcase] Player joined: VmlDev",
        "[native_showcase] Client received greeting: Welcome, VmlDev",
        "[native_showcase] Server received 'thanks' from VmlDev",
        "[VML] Drawing 1 mod HUD layer(s)",
        "[native_showcase] HUD layer drew on a",
        "[native_showcase] Overworld ready, load count 2",
        "[VML] Added 4 mod entity renderer(s)",
        "[native_showcase] Spawned a golem friend next to VmlDev",
        "[native_showcase] Pocket dimension loaded: true",
        "[native_showcase] Terraces at 0 65 0: native_showcase:glow_block in native_showcase:glow_meadow",
        "[native_showcase] Waves terrain follows the density function: true, surface minecraft:grass_block",
        "[native_showcase] Screen opened at",
        "[native_showcase] Screen rendered",
        "[native_showcase] Screen closed, name field was 'VmlDev'",
        "[native_showcase] Config file present: true",
        "[native_showcase] Grinder menu opened: true",
        "[native_showcase] VmlDev rides the golem: true",
        "[native_showcase] Client sees the player riding native_showcase:golem_friend",
        "[VML] Added 1 mod particle provider(s)",
        "[VML] Added 1 mod block entity renderer(s)",
        "[native_showcase] Dynamic texture uploaded: native_showcase:dynamic/noise",
        "[native_showcase] Field of view event received",
        "[VML] Drew block entity renderer of native_showcase:grinder",
        "[VML] World painter native_showcase:compass drew 3 shape(s) and 1 quad batch(es)",
        "[VML] Built mod shader pipeline native_showcase:glow (native_showcase:core/glow)",
        "[VML] Drew mod mob model native_showcase:wisp",
        "[VML] Played mod mob animation wave of native_showcase:wisp",
        "[VML] Created mod particle native_showcase:sparkle",
        "[native_showcase] Camera perspective: THIRD_PERSON_BACK",
        "[native_showcase] Post effect sepia loaded: true, active: native_showcase:sepia",
        "[native_showcase] Post effect cleared: true",
        "[native_showcase] Loaded 2 showcase message(s)",
        "[native_showcase] Loaded 1 client tip(s)",
        "[native_showcase] Client joined a world as VmlDev",
        "[native_showcase] Client sees visits:",
        "[native_showcase] Client sees world info: Welcome to the showcase",
        "[native_showcase] Client left the world",
        "[native_showcase] Loaded 1 banner file(s)",
        "[native_showcase] Client sees golem mood: friendly",
        "[VML] Opened mod menu native_showcase:grinder with 2 slot(s)",
        "[native_showcase] Closing the grinder menu (screen open: true)",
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

// Native API: the showcase mod's own in-game tests, run on Mojang's game test server.
val nativeApiGameTests = scenarios.gameTest("nativeApiGameTests", modJars(":examples:native-showcase-mod")) {
    gameArgumentOverrides.set(listOf("--universe", "universe", "--tests", "native_showcase:*"))
    expectedOutput.set(
        listOf(
            "[VML] Native declarations: 6 block(s), 9 item(s), 3 entity type(s), 1 effect(s), 2 game rule(s), 1 sound(s), 1 command(s), 1 channel(s), 51 game test(s)",
            "[VML] Registered 6 block(s) and 9 item(s) from mods",
            "[VML] Transformed net/minecraft/commands/Commands with [vml:commands]",
            "[VML] Added 1 feature(s) to",
            "[VML] Added 1 natural spawn(s) to",
            "[native_showcase] Loaded 2 showcase message(s)",
            "All 51 required tests passed",
        ),
    )
}

tasks.register("compatibilityMatrix") {
    group = "verification"
    description = "Runs every mixed-loader and regression scenario on the game test server."
    dependsOn(matrix)
}
