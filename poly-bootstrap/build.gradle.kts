plugins {
    id("poly.java-conventions")
    id("poly.minecraft-dev")
}

description = "PolyLoader launcher entry point and Minecraft development run tasks."

// Runs and checks use one Minecraft version: the default, or -PpolyMinecraft=<version> (ADR-0011).
val minecraft = extra["polyMinecraftVersion"] as String
val minecraftVersions = dev.polyloader.devtools.gradle.minecraft.MinecraftVersions.of(project)
val gameLayer = dev.polyloader.devtools.gradle.minecraft.MinecraftVersions.gameLayerClass(minecraft)

dependencies {
    implementation(project(":poly-runtime-impl"))
    // The launcher carries every supported version's adapter and picks one by the game jar's version.
    for (version in minecraftVersions.supported) {
        runtimeOnly(project(":" + dev.polyloader.devtools.gradle.minecraft.MinecraftVersions.adapterModule(version)))
    }
    runtimeOnly(project(":poly-bridge-fabric"))
    runtimeOnly(project(":poly-bridge-forge"))
    implementation(libs.slf4j.api)

    polyDevMod(project(":examples:minimal-native-mod"))
    polyDevMod(project(":examples:custom-system-mod"))
    polyDevMod(project(":examples:transform-demo-mod"))
    polyDevMod(project(":examples:native-showcase-mod"))
    polyDevMod(project(":test-mods:fabric-entrypoint-only"))
}

// The tick probe agent that tickBenchmark attaches to both vanilla and PolyLoader runs.
val tickProbe = configurations.create("tickProbe") {
    isCanBeConsumed = false
    isTransitive = false
}
dependencies {
    tickProbe(project(":tools:tick-probe"))
}
tasks.named<dev.polyloader.devtools.gradle.minecraft.TickBenchmarkTask>("tickBenchmark") {
    probeAgent.from(tickProbe)
    // -PtickBenchmarkRuns=<n> and -PtickBenchmarkTicks=<n> shorten or lengthen a measurement;
    // -PtickBenchmarkHeap=<size> (such as 2g) gives both variants the same fixed heap.
    providers.gradleProperty("tickBenchmarkRuns").orNull?.let { runs = it.toInt() }
    providers.gradleProperty("tickBenchmarkTicks").orNull?.let { holdTicks = it.toInt() }
    providers.gradleProperty("tickBenchmarkHeap").orNull?.let { heapSize = it }
}
tasks.named<dev.polyloader.devtools.gradle.minecraft.FrameBenchmarkTask>("frameBenchmark") {
    probeAgent.from(tickProbe)
    // -PframeBenchmarkRuns=<n> and -PframeBenchmarkSeconds=<n> shorten or lengthen a measurement;
    // -PframeBenchmarkCooldown=<seconds> sets the pause between two client windows (default 20).
    providers.gradleProperty("frameBenchmarkRuns").orNull?.let { runs = it.toInt() }
    providers.gradleProperty("frameBenchmarkSeconds").orNull?.let { measureSeconds = it.toInt() }
    providers.gradleProperty("frameBenchmarkCooldown").orNull?.let { cooldownSeconds = it.toInt() }
}

tasks.named<dev.polyloader.devtools.gradle.minecraft.VerifiedGameRunTask>("serverBootSmokeTest") {
    expectedOutput.addAll(
        "[PolyLoader] Phase BOOTSTRAP",
        "[PolyLoader] Minecraft $minecraft (DEDICATED_SERVER) via adapter minecraft-$minecraft",
        "[PolyLoader] Phase DISCOVERY: 5 mod file(s)",
        "[PolyLoader] Fabric mod fabric_hello 1.0.0 (fabric-entrypoint-only-0.1.0-alpha.1.jar): EXPERIMENTAL - loaded through the Fabric bridge",
        "[fabric_hello] Fabric main entrypoint ran (loaded by poly-game)",
        "[PolyLoader] Loaded mod custom_system_mod 0.1.0",
        "[PolyLoader] Loaded mod minimal_native_mod 0.1.0",
        "[PolyLoader] Phase CONFLICT_RESOLUTION: 1 system(s), 1 replacement(s)",
        "[PolyLoader] System poly:game_brand: com.example.poly.brand.ExampleBrandProvider from custom_system_mod",
        "[PolyLoader] Startup report:",
        "[PolyLoader] Transformation plan: 32 rule(s) accepted, 0 rejected (2 from mods)",
        "[PolyLoader] Access widenings: 1 accepted, 0 rejected",
        "[PolyLoader] Native declarations: 6 block(s), 9 item(s), 3 entity type(s), 1 effect(s), 2 game rule(s), 1 sound(s), 1 command(s), 1 channel(s), 52 game test(s)",
        "[PolyLoader] Game layer $gameLayer started",
        "[minimal_native_mod] Hello from minimal_native_mod 0.1.0 on DEDICATED_SERVER",
        "[PolyLoader] Phase GAME_LAUNCH: net.minecraft.server.Main",
        "You need to agree to the EULA in order to run the server",
        "[PolyLoader] Phase SHUTDOWN: 2 task(s)",
        "[minimal_native_mod] Shutdown task ran",
    )
}

tasks.named<dev.polyloader.devtools.gradle.minecraft.VerifiedGameRunTask>("worldCreateSaveTest") {
    expectedOutput.addAll(
        "[PolyLoader] Minecraft $minecraft (DEDICATED_SERVER) via adapter minecraft-$minecraft, launch target game_test_server",
        "[PolyLoader] Loaded mod minimal_native_mod 0.1.0",
        "[PolyLoader] Phase GAME_LAUNCH: net.minecraft.gametest.Main",
        "[PolyLoader] Access widenings: 1 accepted, 0 rejected",
        "[PolyLoader] Transformed net/minecraft/server/MinecraftServer with [poly:server_brand, poly:server_tick_events, transform_demo_mod:tick_start_nanos, poly:server_stopping_event, poly:worldgen_features, access widening by transform_demo_mod]",
        "[PolyLoader] System poly:game_brand: com.example.poly.brand.ExampleBrandProvider from custom_system_mod",
        "[PolyLoader] Transformed net/minecraft/world/level/storage/LevelStorageSource with [transform_demo_mod:storage_format_name]",
        "[transform_demo_mod] tickServer start time comes from the mod hook; MinecraftServer.tickCount is public: true",
        "[minimal_native_mod] Server started (dedicated=false, tick=0, players=0)",
        "[native_showcase] Overworld ready, load count 1",
        "All 1 required tests passed",
        "[minimal_native_mod] Server stopping after",
        "ThreadedAnvilChunkStorage: All dimensions are saved",
        "[minimal_native_mod] Shutdown task ran",
    )
    expectedFiles.addAll(
        ".poly/startup-report.json",
        ".poly/transformation-report.json",
        "universe/gametestworld/data/minecraft/world_gen_settings.dat",
        "universe/gametestworld/dimensions/minecraft/overworld/region",
    )
}

tasks.named<dev.polyloader.devtools.gradle.minecraft.ClientWorldReloadTask>("clientWorldReloadTest") {
    // The showcase leaves the world after its demo, so leaving is checked too.
    systemProperties.add("native_showcase.leaveAfterDemo=true")
    expectedOutput.addAll(
        "[PolyLoader] Phase GAME_LAUNCH: net.minecraft.client.main.Main",
        "[minimal_native_mod] Client entrypoint called",
        "[PolyLoader] poly:game_brand reported 'poly/example' to Minecraft (CLIENT)",
        "[fabric_hello] Fabric client entrypoint ran",
        "[minimal_native_mod] Server started (dedicated=false",
        "PolyDev joined the game",
        "[PolyLoader] Added 1 mod key binding(s) to the controls",
        "[PolyLoader] Registered 6 block(s) and 9 item(s) from mods",
        "[PolyLoader] Answered configuration exchange native_showcase:handshake",
        "[native_showcase] Handshake with PolyDev: showcase 0.1.0",
        "[PolyLoader] Configuration exchange native_showcase:handshake with PolyDev: answered, accepted",
        "[native_showcase] Player joined: PolyDev",
        "[native_showcase] Client received greeting: Welcome, PolyDev",
        "[native_showcase] Server received 'thanks' from PolyDev",
        "[PolyLoader] Drawing 1 mod HUD layer(s)",
        "[native_showcase] HUD layer drew on a",
        "[native_showcase] Overworld ready, load count 2",
        "[PolyLoader] Added 4 mod entity renderer(s)",
        "[native_showcase] Spawned a golem friend next to PolyDev",
        "[native_showcase] Pocket dimension loaded: true",
        "[native_showcase] Terraces at 0 65 0: native_showcase:glow_block in native_showcase:glow_meadow",
        "[native_showcase] Waves terrain follows the density function: true, surface minecraft:grass_block",
        "[native_showcase] Screen opened at",
        "[native_showcase] Screen rendered",
        "[native_showcase] Screen closed, name field was 'PolyDev'",
        "[native_showcase] Config file present: true",
        "[native_showcase] Grinder menu opened: true",
        "[native_showcase] PolyDev rides the golem: true",
        "[native_showcase] Client sees the player riding native_showcase:golem_friend",
        "[PolyLoader] Added 1 mod particle provider(s)",
        "[PolyLoader] Added 1 mod block entity renderer(s)",
        "[native_showcase] Dynamic texture uploaded: native_showcase:dynamic/noise",
        "[native_showcase] Field of view event received",
        "[PolyLoader] Drew block entity renderer of native_showcase:grinder",
        "[PolyLoader] World painter native_showcase:compass drew 3 shape(s) and 2 quad batch(es)",
        "[PolyLoader] Built mod shader pipeline native_showcase:glow (native_showcase:core/glow)",
        "[PolyLoader] Built mod shader pipeline native_showcase:pulse (native_showcase:core/pulse) with 1 texture(s) and 2 uniform(s)",
        "[PolyLoader] Uploaded ModUniforms of mod shader pipeline native_showcase:pulse",
        "[PolyLoader] Bound ModUniforms of mod shader pipeline native_showcase:pulse (2 field(s), 32 bytes)",
        "[native_showcase] Grinder draws lamp state native_showcase:lamp[color=blue, lit=true]",
        "[PolyLoader] Drew mod mob model native_showcase:wisp",
        "[PolyLoader] Played mod mob animation wave of native_showcase:wisp",
        "[PolyLoader] Created mod particle native_showcase:sparkle",
        "[native_showcase] Camera perspective: THIRD_PERSON_BACK",
        "[native_showcase] Post effect sepia loaded: true, active: native_showcase:sepia",
        "[native_showcase] Post effect cleared: true",
        "[native_showcase] Loaded 2 showcase message(s)",
        "[native_showcase] Loaded 1 client tip(s)",
        "[native_showcase] Client joined a world as PolyDev",
        "[native_showcase] Client sees visits:",
        "[native_showcase] Client sees world info: Welcome to the showcase",
        "[native_showcase] Client left the world",
        "[native_showcase] Loaded 1 banner file(s)",
        "[native_showcase] Client sees golem mood: friendly",
        "[PolyLoader] Opened mod menu native_showcase:grinder with 2 slot(s)",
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

val scenarios = extensions.getByType<dev.polyloader.devtools.gradle.minecraft.GameTestScenarios>()
val native = ":examples:minimal-native-mod"
val fabric = ":test-mods:fabric-entrypoint-only"
val neoforge = ":test-mods:neoforge-blocked"
val nativeHello = "[minimal_native_mod] Hello from minimal_native_mod 0.1.0 on DEDICATED_SERVER"
val fabricHello = "[fabric_hello] Fabric main entrypoint ran (loaded by poly-game)"
val neoforgeBlocked = "[PolyLoader] NeoForge mod blocked_example 1.0.0 (neoforge-blocked-0.1.0-alpha.1.jar): BLOCKED - NOT loaded"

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
            "[PolyLoader] Rejected transformation: POLY-TRANSFORM-004 rule=poly:server_brand",
            "[PolyLoader] Rejected transformation: POLY-TRANSFORM-004 rule=transform_conflict:server_brand",
            nativeHello,
        )
    },
)

// Native API: the showcase mod's own in-game tests, run on Mojang's game test server.
val nativeApiGameTests = scenarios.gameTest("nativeApiGameTests", modJars(":examples:native-showcase-mod")) {
    gameArgumentOverrides.set(listOf("--universe", "universe", "--tests", "native_showcase:*"))
    expectedOutput.set(
        listOf(
            "[PolyLoader] Native declarations: 6 block(s), 9 item(s), 3 entity type(s), 1 effect(s), 2 game rule(s), 1 sound(s), 1 command(s), 1 channel(s), 52 game test(s)",
            "[PolyLoader] Registered 6 block(s) and 9 item(s) from mods",
            "[PolyLoader] Transformed net/minecraft/commands/Commands with [poly:commands]",
            "[PolyLoader] Added 1 feature(s) to",
            "[PolyLoader] Added 1 natural spawn(s) to",
            "[native_showcase] Loaded 2 showcase message(s)",
            "All 52 required tests passed",
        ),
    )
}

tasks.register("compatibilityMatrix") {
    group = "verification"
    description = "Runs every mixed-loader and regression scenario on the game test server."
    dependsOn(matrix)
}
