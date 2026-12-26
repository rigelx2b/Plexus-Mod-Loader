import java.io.IOException
import java.util.Properties
import java.util.concurrent.Callable
import java.util.zip.GZIPInputStream
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

plugins {
    id("plexus.java-conventions")
    id("plexus.minecraft-dev")
}

description = "Plexus Mod Loader launcher entry point and Minecraft development run tasks."

// Jar names of the example and test mods in expected log lines.
val testModVersion = project.version.toString()

// Runs and checks use one Minecraft version: the default, or -PplexusMinecraft=<version> (ADR-0011).
val minecraft = extra["plexusMinecraftVersion"] as String
val minecraftVersions = dev.plexusmodloader.devtools.gradle.minecraft.MinecraftVersions.of(project)
// A hotfix (hotfixes.<version>) runs on the modules, adapter and game layer of the version it is listed under.
val minecraftModules = minecraftVersions.modulesVersion(minecraft)
val gameLayer = dev.plexusmodloader.devtools.gradle.minecraft.MinecraftVersions.gameLayerClass(minecraftModules)
// The line showing that a stopping server saved every world. The game logged one up to 26.2; 26.3 logs none, so
// there the check reads Plexus Mod Loader's line from the end of MinecraftServer.stopServer (LifecycleHooks).
val worldsSavedLine =
    if (minecraftModules == "26.1" || minecraftModules == "26.2" || minecraftModules.startsWith("1.")) {
        "ThreadedAnvilChunkStorage: All dimensions are saved"
    } else {
        "[Plexus Mod Loader] Server stopped after saving and closing its worlds"
    }
// Plexus Mod Loader's packs for other loaders' mods, when the host's Fabric API build makes none (ForeignModPacks).
val foreignModPacksLine = "[Plexus Mod Loader] Adding resource and data packs for"

// Whether Plexus Mod Loader has a NeoForge release for this version (the list the runtime reads; 1.20.1 has none).
val hasNeoForgeRelease = Properties().apply {
    rootProject.file("plexus-bridge-forge/src/main/resources/dev/plexusmodloader/compat/forge/neoforge-releases.properties")
        .inputStream().use(::load)
}.containsKey(minecraft)

dependencies {
    implementation(project(":plexus-runtime-impl"))
    // The launcher carries every supported version's adapter and picks one by the game jar's version.
    for (version in minecraftVersions.supported) {
        runtimeOnly(project(":" + dev.plexusmodloader.devtools.gradle.minecraft.MinecraftVersions.adapterModule(version)))
    }
    // An experimental version (ADR-0019) only when this build runs it, so the installer never carries it.
    if (minecraftVersions.isExperimental(minecraftModules)) {
        runtimeOnly(project(":" + dev.plexusmodloader.devtools.gradle.minecraft.MinecraftVersions.adapterModule(minecraftModules)))
    }
    runtimeOnly(project(":plexus-bridge-fabric"))
    runtimeOnly(project(":plexus-bridge-forge"))
    implementation(libs.slf4j.api)

    // runClient's mods; the public source has no examples/ or test-mods/ (settings.gradle.kts).
    for (path in listOf(
        ":examples:minimal-native-mod",
        ":examples:custom-system-mod",
        ":examples:transform-demo-mod",
        ":examples:native-showcase-mod",
        ":test-mods:fabric-entrypoint-only",
    )) {
        if (findProject(path) != null) {
            plexusDevMod(project(path))
        }
    }
}

// Plexus Mod Loader's own Java agent (ADR-0024): the launcher profile starts it with -javaagent:<this jar>. It only keeps
// the Instrumentation, to put Forge's file systems on the JVM class path when Forge mods are present.
tasks.jar {
    manifest {
        attributes("Premain-Class" to "dev.plexusmodloader.bootstrap.SystemClassPathAgent")
    }
}

// The tick probe agent that tickBenchmark attaches to both vanilla and Plexus Mod Loader runs.
val tickProbe = configurations.create("tickProbe") {
    isCanBeConsumed = false
    isTransitive = false
}
// The public source has no tools/ (settings.gradle.kts); the benchmarks then have no probe agent to attach.
if (findProject(":tools:tick-probe") != null) {
    dependencies {
        tickProbe(project(":tools:tick-probe"))
    }
}
tasks.named<dev.plexusmodloader.devtools.gradle.minecraft.TickBenchmarkTask>("tickBenchmark") {
    probeAgent.from(tickProbe)
    // -PtickBenchmarkRuns=<n> and -PtickBenchmarkTicks=<n> shorten or lengthen a measurement;
    // -PtickBenchmarkHeap=<size> (such as 2g) gives both variants the same fixed heap.
    providers.gradleProperty("tickBenchmarkRuns").orNull?.let { runs = it.toInt() }
    providers.gradleProperty("tickBenchmarkTicks").orNull?.let { holdTicks = it.toInt() }
    providers.gradleProperty("tickBenchmarkHeap").orNull?.let { heapSize = it }
}
// Profiling, for every tick benchmark: -PtickBenchmarkJfrSettings=<default|profile|file.jfc> sets the recording's
// settings, and -PtickBenchmarkTickEvents=true makes the tick probe commit each tick as a JFR event. Every variant of a
// run gets the same setting; the JSON then says it was a profiling run.
tasks.withType<dev.plexusmodloader.devtools.gradle.minecraft.TickBenchmarkTask>().configureEach {
    providers.gradleProperty("tickBenchmarkJfrSettings").orNull?.let { jfrSettings = it }
    providers.gradleProperty("tickBenchmarkTickEvents").orNull?.let { tickEvents = it.toBoolean() }
}
tasks.named<dev.plexusmodloader.devtools.gradle.minecraft.FrameBenchmarkTask>("frameBenchmark") {
    probeAgent.from(tickProbe)
    // -PframeBenchmarkRuns=<n> and -PframeBenchmarkSeconds=<n> shorten or lengthen a measurement;
    // -PframeBenchmarkCooldown=<seconds> sets the pause between two client windows (default 20).
    providers.gradleProperty("frameBenchmarkRuns").orNull?.let { runs = it.toInt() }
    providers.gradleProperty("frameBenchmarkSeconds").orNull?.let { measureSeconds = it.toInt() }
    providers.gradleProperty("frameBenchmarkCooldown").orNull?.let { cooldownSeconds = it.toInt() }
}

// The game test server starts at Mojang's net.minecraft.gametest.Main from 1.21.5 on; the 1.20.1, 1.20.4 and 1.21.1 server jars
// have none, so those versions start at their game layer's own GameTestMain (gametest package).
val gameTestMain =
    if (minecraftModules in setOf("1.20.1", "1.20.4", "1.21.1")) {
        "dev.plexusmodloader.game.layer.v${minecraftModules.replace('.', '_')}.gametest.GameTestMain"
    } else {
        "net.minecraft.gametest.Main"
    }

// The server rules of each adapter differ with what the version has. 1.21.11 has no
// plexus:builtin_registries_refreeze; 1.20.1 needs no payload decoding rules and runs configuration exchanges in the
// login phase.
val transformationPlanLines =
    when (minecraftModules) {
        // 2026-11-07: counted again after the 2.1.0 Native API hooks (all accepted, none rejected).
        "1.20.1" -> listOf("[Plexus Mod Loader] Transformation plan: 68 rule(s) accepted, 0 rejected (2 from mods)")
        "1.20.4" -> listOf("[Plexus Mod Loader] Transformation plan: 70 rule(s) accepted, 0 rejected (2 from mods)")
        // 1.21.1: plexus:custom_payload_encoding (ADR-0026 40) since 2.1.10.
        "1.21.1" -> listOf("[Plexus Mod Loader] Transformation plan: 71 rule(s) accepted, 0 rejected (2 from mods)")
        "26.3" -> listOf("[Plexus Mod Loader] Transformation plan: 69 rule(s) accepted, 0 rejected (2 from mods)")
        // 1.21.11: plexus:custom_payload_encoding since 3.0.0.
        else -> listOf("[Plexus Mod Loader] Transformation plan: 70 rule(s) accepted, 0 rejected (2 from mods)")
    }

tasks.named<dev.plexusmodloader.devtools.gradle.minecraft.VerifiedGameRunTask>("serverBootSmokeTest") {
    expectedOutput.addAll(
        "[Plexus Mod Loader] Phase BOOTSTRAP",
        "[Plexus Mod Loader] Minecraft $minecraft (DEDICATED_SERVER) via adapter minecraft-$minecraftModules",
        "[Plexus Mod Loader] Phase DISCOVERY: 5 mod file(s)",
        "[Plexus Mod Loader] Fabric mod fabric_hello 1.0.0 (fabric-entrypoint-only-$testModVersion.jar): EXPERIMENTAL - loaded through the Fabric bridge",
        "[fabric_hello] Fabric main entrypoint ran (loaded by plexus-game)",
        "[Plexus Mod Loader] Loaded mod custom_system_mod 0.1.0",
        "[Plexus Mod Loader] Loaded mod minimal_native_mod 0.1.0",
        "[Plexus Mod Loader] Phase CONFLICT_RESOLUTION: 1 system(s), 1 replacement(s), 1 extension(s)",
        "[Plexus Mod Loader] System plexus:game_brand: com.example.plexus.brand.ExampleBrandProvider from custom_system_mod",
        "[Plexus Mod Loader] System plexus:game_brand extension: com.example.plexus.brand.ExampleBrandExtension from custom_system_mod",
        "[Plexus Mod Loader] Startup report:",
        *transformationPlanLines.toTypedArray(),
        "[Plexus Mod Loader] Access widenings: 1 accepted, 0 rejected",
        "[Plexus Mod Loader] Native declarations: 8 block(s), 18 item(s), 3 entity type(s), 1 effect(s), 2 game rule(s), 1 sound(s), 1 command(s), 1 channel(s), 97 game test(s)",
        "[Plexus Mod Loader] Game layer $gameLayer started",
        "[minimal_native_mod] Hello from minimal_native_mod 0.1.0 on DEDICATED_SERVER",
        "[Plexus Mod Loader] Phase GAME_LAUNCH: net.minecraft.server.Main",
        "You need to agree to the EULA in order to run the server",
        "[Plexus Mod Loader] Phase SHUTDOWN: 2 task(s)",
        "[minimal_native_mod] Shutdown task ran",
    )
}

tasks.named<dev.plexusmodloader.devtools.gradle.minecraft.VerifiedGameRunTask>("worldCreateSaveTest") {
    expectedOutput.addAll(
        "[Plexus Mod Loader] Minecraft $minecraft (DEDICATED_SERVER) via adapter minecraft-$minecraftModules, launch target game_test_server",
        "[Plexus Mod Loader] Loaded mod minimal_native_mod 0.1.0",
        "[Plexus Mod Loader] Phase GAME_LAUNCH: $gameTestMain",
        "[Plexus Mod Loader] Access widenings: 1 accepted, 0 rejected",
        // A Fabric mod is installed (fabric_hello), so call redirects and the hooks before a return come after the
        // Fabric stage (ADR-0020).
        "[Plexus Mod Loader] Transformed net/minecraft/server/MinecraftServer with [plexus:server_brand, plexus:server_tick_events, plexus:server_running, plexus:server_stopping_event, plexus:world_unloaded, plexus:worldgen_features, access widening by transform_demo_mod]",
        "[Plexus Mod Loader] Transformed net/minecraft/server/MinecraftServer with [plexus:server_tick_end, transform_demo_mod:tick_start_nanos, plexus:server_stopped, plexus:world_loaded]",
        "[Plexus Mod Loader] System plexus:game_brand: com.example.plexus.brand.ExampleBrandProvider from custom_system_mod",
        // The example's brand extension runs around its replacement when the server asks for its brand (ADR-0056).
        "[custom_system_mod] Brand extension saw 'plexus/example' (DEDICATED_SERVER)",
        "[Plexus Mod Loader] Transformed net/minecraft/world/level/storage/LevelStorageSource with [transform_demo_mod:storage_format_name]",
        "[transform_demo_mod] tickServer start time comes from the mod hook; MinecraftServer.tickCount is public: true",
        "[minimal_native_mod] Server started (dedicated=false, tick=0, players=0)",
        "[native_showcase] Overworld ready, load count 1",
        "All 1 required tests passed",
        "[minimal_native_mod] Server stopping after",
        worldsSavedLine,
        "[minimal_native_mod] Shutdown task ran",
    )
    expectedFiles.addAll(".plexus/startup-report.json", ".plexus/transformation-report.json")
    if (minecraft.startsWith("1.")) {
        // 1.x worlds (an experimental version, ADR-0019) keep the world generation settings in level.dat and the
        // overworld's region files at the world's top level.
        expectedFiles.addAll("universe/gametestworld/level.dat", "universe/gametestworld/region")
    } else {
        expectedFiles.addAll(
            "universe/gametestworld/data/minecraft/world_gen_settings.dat",
            "universe/gametestworld/dimensions/minecraft/overworld/region",
        )
    }
}

tasks.named<dev.plexusmodloader.devtools.gradle.minecraft.ClientWorldReloadTask>("clientWorldReloadTest") {
    // The showcase leaves the world after its demo, so leaving is checked too.
    systemProperties.add("native_showcase.leaveAfterDemo=true")
    // Plexus Mod Loader's early loading window (no host loader here): opened, drawn, closed when the game's window shows.
    // Only 26.x adapters name the game's logo and have a layer that says when its window shows (loadingScreenLogo).
    systemProperties.add("plexus.earlyWindow.snapshots=.plexus")
    if (!minecraft.startsWith("1.")) {
        expectedOutput.addAll(
            "[Plexus Mod Loader] Early loading window opened",
            "[Plexus Mod Loader] Early loading window closed",
        )
    }
    expectedOutput.addAll(
        "[Plexus Mod Loader] Phase GAME_LAUNCH: net.minecraft.client.main.Main",
        "[minimal_native_mod] Client entrypoint called",
        "[Plexus Mod Loader] plexus:game_brand reported 'plexus/example' to Minecraft (CLIENT)",
        "[fabric_hello] Fabric client entrypoint ran",
        "[minimal_native_mod] Server started (dedicated=false",
        "PlexusDev joined the game",
        "[Plexus Mod Loader] Added 1 mod key binding(s) to the controls",
        "[Plexus Mod Loader] Registered 8 block(s) and 18 item(s) from mods",
        "[Plexus Mod Loader] Answered configuration exchange native_showcase:handshake",
        "[native_showcase] Handshake with PlexusDev: showcase 0.1.0",
        "[Plexus Mod Loader] Configuration exchange native_showcase:handshake with PlexusDev: answered, accepted",
        "[native_showcase] Player joined: PlexusDev",
        "[native_showcase] Client received greeting: Welcome, PlexusDev",
        "[native_showcase] Client sees synchronised spark affinity 3.0",
        "[native_showcase] Server received 'thanks' from PlexusDev",
        "[Plexus Mod Loader] Drawing 1 mod HUD layer(s)",
        "[native_showcase] HUD layer drew on a",
        "[native_showcase] Overworld ready, load count 2",
        "[Plexus Mod Loader] Added 4 mod entity renderer(s)",
        "[native_showcase] Spawned a golem friend next to PlexusDev",
        "[native_showcase] Pocket dimension loaded: true",
        "[native_showcase] Terraces at 0 65 0: native_showcase:glow_block in native_showcase:glow_meadow",
        "[native_showcase] Waves terrain follows the density function: true, surface minecraft:grass_block",
        "[native_showcase] Screen opened at",
        "[native_showcase] Screen rendered",
        "[native_showcase] Screen closed, name field was 'PlexusDev'",
        "[native_showcase] Config file present: true",
        "[native_showcase] Grinder menu opened: true",
        "[native_showcase] PlexusDev rides the golem: true",
        "[native_showcase] Client sees the player riding native_showcase:golem_friend",
        "[Plexus Mod Loader] Added 1 mod particle provider(s)",
        "[Plexus Mod Loader] Added 1 mod block entity renderer(s)",
        "[native_showcase] Dynamic texture uploaded: native_showcase:dynamic/noise",
        "[native_showcase] Field of view event received",
        "[Plexus Mod Loader] Drew block entity renderer of native_showcase:grinder",
        "[Plexus Mod Loader] World painter native_showcase:compass drew 3 shape(s) and 2 quad batch(es)",
        "[Plexus Mod Loader] Built mod shader pipeline native_showcase:glow (native_showcase:core/glow)",
        "[Plexus Mod Loader] Built mod shader pipeline native_showcase:pulse (native_showcase:core/pulse) with 1 texture(s) and 2 uniform(s)",
        "[native_showcase] Grinder draws lamp state native_showcase:lamp[color=blue, lit=true]",
        "[Plexus Mod Loader] Drew mod mob model native_showcase:wisp",
        "[Plexus Mod Loader] Played mod mob animation wave of native_showcase:wisp",
        "[Plexus Mod Loader] Created mod particle native_showcase:sparkle",
        "[native_showcase] Camera perspective: THIRD_PERSON_BACK",
        "[native_showcase] Post effect sepia loaded: true, active: native_showcase:sepia",
        "[native_showcase] Post effect cleared: true",
        "[native_showcase] Loaded 2 showcase message(s)",
        "[native_showcase] Loaded 1 client tip(s)",
        "[native_showcase] Client joined a world as PlexusDev",
        "[native_showcase] Client sees visits:",
        "[native_showcase] Client sees world info: Welcome to the showcase",
        "[native_showcase] Client left the world",
        "[native_showcase] Loaded 1 banner file(s)",
        "[native_showcase] Client sees golem mood: friendly",
        "[Plexus Mod Loader] Opened mod menu native_showcase:grinder with 2 slot(s)",
        "[native_showcase] Closing the grinder menu (screen open: true)",
        // Leaving the world opens the title screen, which shows the mod counts per loader above the version text
        // (options.txt names no language, so English).
        "[Plexus Mod Loader] Loaded mods per loader: 4 Plexus, 1 Fabric, 0 Quilt, 0 Forge",
        "[Plexus Mod Loader] Title screen: 2 line(s) of mod counts drawn above the version text: Plexus mods: 4 | Fabric mods: 1",
    )
    // Minecraft 1.20.4 reads a level.dat without a Player tag, as a game test server saves it, as an empty player and
    // places the world's owner at 0 0 0 (LevelStorageSource.readLevelDataTagFixed, orElseEmptyMap). The golem spawned
    // next to the player would fall to its death before the demo rides it, so the showcase starts on the flat ground.
    if (minecraftModules == "1.20.4") {
        systemProperties.add("native_showcase.joinGroundY=-60")
    }
    // 1.20.x shaders have no uniform block for mods: each mod uniform is set on the program by name.
    if (minecraftModules in setOf("1.20.1", "1.20.4")) {
        expectedOutput.add("[Plexus Mod Loader] Uploaded 2 uniform(s) of mod shader pipeline native_showcase:pulse")
    } else {
        expectedOutput.addAll(
            "[Plexus Mod Loader] Uploaded ModUniforms of mod shader pipeline native_showcase:pulse",
            "[Plexus Mod Loader] Bound ModUniforms of mod shader pipeline native_showcase:pulse (2 field(s), 32 bytes)",
        )
    }
}

// End-user installation: the installer jar installs a launcher profile into a fresh launcher folder, and the
// profile is started the way the Minecraft Launcher starts it, with mods in mods/ (opens a window).
val installerJarFiles = configurations.create("installerJar") {
    isCanBeConsumed = false
    isCanBeResolved = true
}
dependencies {
    installerJarFiles(project(mapOf("path" to ":plexus-installer", "configuration" to "installerJarElements")))
}
// One installer launch scenario: every launcher profile task wires the installer jar, the client launch spec, the JDK
// and the saved world of worldCreateSaveTest the same way; only the mods, the world name, the run folder and the
// expected lines differ.
// Window runs before 26.1: the Fabric and NeoForge session mods are built against 26.x, and Fabric mods do not run next
// to Forge on 1.20.x, so a Plexus Mod (Native API, the same on every version) plays 200 ticks and leaves the world.
val plexusDrivesClient = minecraft.startsWith("1.")
fun clientSession(loader: String): String =
    if (plexusDrivesClient) ":test-mods:plexus-client-session" else ":test-mods:$loader-client-session"
fun clientSessionLines(loader: String): List<String> =
    if (plexusDrivesClient) {
        listOf(
            "[plexus_client_session] 200 client ticks in the world; save and quit",
            "[plexus_client_session] Client left the world",
        )
    } else {
        listOf(
            "[${loader}_client_session] 200 client ticks in the world; save and quit",
            "[${loader}_client_session] left the saved world; stopping the client",
        )
    }

fun launcherProfile(name: String, profileDirectory: String, configure: dev.plexusmodloader.devtools.gradle.minecraft.LauncherProfileLaunchTask.() -> Unit) {
    tasks.register<dev.plexusmodloader.devtools.gradle.minecraft.LauncherProfileLaunchTask>(name) {
        group = "verification"
        val worldCreateSave = tasks.named<dev.plexusmodloader.devtools.gradle.minecraft.VerifiedGameRunTask>("worldCreateSaveTest")
        dependsOn(worldCreateSave)
        installerJar.set(layout.file(installerJarFiles.elements.map { it.single().asFile }))
        launchSpecFile.set(tasks.named<dev.plexusmodloader.devtools.gradle.minecraft.PrepareMinecraftTask>("prepareMinecraftClient")
            .flatMap { it.launchSpecFile })
        javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
        sourceWorld.set(worldCreateSave.flatMap { it.runDirectory.dir("universe/gametestworld") })
        runDirectory.set(layout.buildDirectory.dir(profileDirectory))
        configure()
    }
}

launcherProfile("launcherProfileTest", "plexus/launcher-profile-$minecraft/minecraft") {
    description = "Installs Plexus Mod Loader with the installer jar and starts the profile like the Minecraft Launcher (opens a window)."
    // fabric-mixin: the installed profile must carry Mixin and MixinExtras, which only Fabric mods need (ADR-0020).
    // quilt-hello: a Quilt mod gets Quilt Loader's API, its Mixin and access wideners from the installed profile too
    // (Quilt full support Q8).
    modJars.from(modJars(
        ":examples:minimal-native-mod", ":examples:native-showcase-mod", ":test-mods:fabric-entrypoint-only",
        ":test-mods:fabric-mixin", ":test-mods:quilt-hello"))
    worldName.set("plexus_profile")
    timeoutSeconds.set(180)
    expectedOutput.addAll(
        "[Plexus Mod Loader] Phase GAME_LAUNCH: net.minecraft.client.main.Main",
        "[minimal_native_mod] Client entrypoint called",
        "[fabric_hello] Fabric client entrypoint ran",
        "[fabric_mixin] client createTitle @Inject ran",
        "[fabric_mixin] getGameInstance() is this client: true",
        "[quilt_hello] client entrypoint ran",
        "[quilt_hello] entrypoint order: pre_launch -> preLaunch -> main",
        "[quilt_hello] MinecraftQuiltLoader.getEnvironmentType() = CLIENT, QuiltLoader.getRawGameVersion() = $minecraft",
        "[quilt_hello] access wideners: OptionsAmbientOcclusionFix.updateValue public = true, Mth.SIN public = true",
        "[quilt_hello] nested quilt_nested_lib is ready",
        // The integrated server's tick, once the world is open.
        "[quilt_hello] Quilt mod's Mixin: tickServer @Inject ran",
        "[Plexus Mod Loader] Configuration exchange native_showcase:handshake with PlexusDev: answered, accepted",
        "[native_showcase] HUD layer drew on a",
        "PlexusDev joined the game",
    )
    // Without Forge mods nothing of Forge is downloaded (ADR-0024).
    absentPaths.add(".plexus/forge")
}

// Mixed-loader matrix (design doc §15.4) and regression scenarios, each on a fresh game test server.
fun modJars(vararg projects: String): FileCollection {
    // The public source has no examples/ or test-mods/ (settings.gradle.kts): a task that needs them fails when it runs,
    // not while the build is configured.
    val missing = projects.filter { findProject(it) == null }
    if (missing.isNotEmpty()) {
        return files(provider<List<File>> {
            throw GradleException("This task needs the test mods ${missing.joinToString()}, which are not in this source" +
                " (examples/ and test-mods/ are left out of the public repository)")
        })
    }
    return configurations.detachedConfiguration(*projects.map { dependencies.project(mapOf("path" to it)) }.toTypedArray())
        .apply {
            isTransitive = false
            attributes {
                attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
                attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
                attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
            }
        }
}

val scenarios = extensions.getByType<dev.plexusmodloader.devtools.gradle.minecraft.GameTestScenarios>()
val native = ":examples:minimal-native-mod"
val fabric = ":test-mods:fabric-entrypoint-only"
val neoforge = ":test-mods:neoforge-blocked"
val nativeHello = "[minimal_native_mod] Hello from minimal_native_mod 0.1.0 on DEDICATED_SERVER"
val fabricHello = "[fabric_hello] Fabric main entrypoint ran (loaded by plexus-game)"
val nativeLib = ":test-mods:native-library"
// Logs how host-defined classes are attributed (ADR-0055); scenarios name the classes in plexus.test.attributionProbe.
val attributionProbe = ":test-mods:native-attribution-probe"
val fabricLib = ":test-mods:fabric-library"
val gameTestHarness = ":test-mods:fabric-gametest-harness"
// A file in the mods folder that is not a readable jar, like a cut-off download.
val corruptJar = tasks.register("corruptTestJar") {
    val jar = layout.buildDirectory.file("plexus/test-jars/corrupt-download.jar")
    outputs.file(jar)
    doLast { jar.get().asFile.apply { parentFile.mkdirs(); writeText("this download was cut off") } }
}
val neoforgeBlocked ="[Plexus Mod Loader] NeoForge mod blocked_example 1.0.0 (neoforge-blocked-$testModVersion.jar): BLOCKED - NOT loaded"
// What must not show in the Quilt scenarios: entrypoints nothing may run (the client entrypoint on a server,
// the quilt.mod.json side of a jar that also has fabric.mod.json, a nested if_required mod nobody requires), a bridge
// that threw, and crashes.
val quiltUnexpected = listOf(
    "[quilt_hello] client entrypoint ran",
    "[fabric_quilt_dual] Quilt entrypoint ran",
    "[quilt_nested_unused] initialised",
    // The nested mod left out with 307 does not make its container "work only in part".
    "PLEXUS-COMPAT-124",
    // quilt_hello's own nested library is not a QSL module (308 once said so).
    "the QSL module 'quilt_nested_lib'",
    "PLEXUS-COMPAT-002",
    "Exception in thread",
    "Caused by: ",
    "---- Minecraft Crash Report ----",
)
// What quilt_hello (test-mods/quilt-hello) reports wherever it runs: its assessment, its nested mods, the order of its
// entrypoints, Quilt Loader's API, its Mixin, its access wideners and Quilt's annotation stripping on the server.
val quiltHelloLines = listOf(
    "[Plexus Mod Loader] Quilt mod quilt_hello 1.0.0 (quilt-hello-$testModVersion.jar): EXPERIMENTAL - loaded through the Quilt bridge",
    // QSL's init entrypoint is a Fabric ModInitializer, so it runs as Fabric main (PLEXUS-COMPAT-311).
    "PLEXUS-COMPAT-311 [limited] QSL entrypoints [init com.example.compat.quilthello.QslInit]: run as Fabric entrypoints",
    "[quilt_hello] QSL init entrypoint ran",
    "PLEXUS-COMPAT-304 [limited] entrypoint 'quilt_hello:custom': not run by Plexus Mod Loader; other mods can get it through QuiltLoader.getEntrypoints and FabricLoader.getEntrypoints",
    "PLEXUS-COMPAT-131 [limited] mixins: 1 Mixin configuration(s), 1 for DEDICATED_SERVER (quilt_hello.mixins.json)",
    "PLEXUS-COMPAT-129 [limited] class tweaker: quilt_hello.accesswidener (accessWidener, official): 1 line(s)",
    "PLEXUS-COMPAT-129 [limited] class tweaker: quilt_hello_extra.accesswidener (accessWidener, official): 1 line(s)",
    "[Plexus Mod Loader] Fabric mod fabric_nested_lib 2.0.0 (fabric-nested-lib.jar): EXPERIMENTAL - loaded through the Fabric bridge",
    "PLEXUS-COMPAT-120 [limited] nested jar: inside quilt-hello-$testModVersion.jar as META-INF/jars/fabric-nested-lib.jar",
    "[Plexus Mod Loader] Quilt mod quilt_nested_lib 1.0.0 (quilt-nested-lib.jar): EXPERIMENTAL - loaded through the Quilt bridge",
    "PLEXUS-COMPAT-120 [limited] nested jar: inside quilt-hello-$testModVersion.jar as META-INF/jars/quilt-nested-lib.jar",
    "[Plexus Mod Loader] Quilt mod quilt_nested_unused 1.0.0 (quilt-nested-unused.jar): BLOCKED - NOT loaded",
    "PLEXUS-COMPAT-307 [blocking] load type: it is nested in quilt-hello-$testModVersion.jar and loads only when a loaded mod requires it",
    "[Plexus Mod Loader] Mixin: 1 configuration(s) from 0 Fabric mod(s) and 1 Quilt mod(s) for DEDICATED_SERVER",
    "[quilt_hello] Quilt pre_launch ran for quilt_hello 1.0.0",
    "[quilt_hello] Fabric preLaunch ran",
    "[quilt_nested_lib] initialised; source path has 2 part(s), the last is /META-INF/jars/quilt-nested-lib.jar",
    "[fabric_nested_lib] initialised, deep library is two levels down",
    "[quilt_hello] entrypoint order: pre_launch -> preLaunch -> main",
    "[quilt_hello] MinecraftQuiltLoader.getEnvironmentType() = SERVER, QuiltLoader.getRawGameVersion() = $minecraft",
    "[quilt_hello] sees fabric_nested_lib: NORMAL_FABRIC, group loader.fabric, version 2.0.0",
    "[quilt_hello] sees minimal_native_mod: OTHER, group loader.plexus, version 0.1.0",
    "[quilt_hello] sees minecraft: BUILTIN, group builtin, version $minecraft",
    "[quilt_hello] fabricloader is provided by quilt_loader; quilt_nested_unused is loaded: false",
    "[quilt_hello] own metadata: version 1.0.0, group dev.plexusmodloader.test, name Quilt Hello, licenses [MIT], contributors [PlexusDev [Owner], Helper [Tester]], homepage https://example.com/quilt_hello, settings answer = 42",
    "[quilt_hello] provides [quilt_hello_api 1.0.0, quilt_hello_versioned 3.0.0]; isModLoaded(\"quilt_hello_api\") = true, quilt_hello_versioned is from quilt_hello",
    "[quilt_hello] 1 custom entrypoint(s) from quilt_hello: hello through a Quilt custom entrypoint; FabricLoader.getEntrypoints gives the same instance: true",
    "[quilt_hello] the main entrypoint QuiltLoader returns is this instance: true",
    "[quilt_hello] FabricLoader sees quilt_hello as type quilt, version 1.0.0",
    "[quilt_hello] getModContainer(QuiltHello.class) = quilt_hello",
    "[quilt_hello] stripped on SERVER: @ClientOnly method present = false, @DedicatedServerOnly method present = true, @Requires(\"absent_mod\") field present = false, @Requires(\"quilt_loader\") field present = true",
    "[quilt_hello] access wideners: OptionsAmbientOcclusionFix.updateValue public = true, Mth.SIN public = true",
    "[quilt_hello] nested quilt_nested_lib is ready",
    "[quilt_hello] Quilt mod's Mixin: tickServer @Inject ran",
)

// NeoForge through FML 11 on Plexus Mod Loader (ADR-0026; on by default, -Dplexus.neoforge=off turns it off). FML reflects
// into java.lang.invoke; Plexus Mod Loader's Java agent opens it to FML's modules, as the launcher profile and the server's
// launch jar start it. Without the agent NeoForge mods are left out (PLEXUS-COMPAT-216).
val plexusAgentJar = tasks.jar.flatMap { it.archiveFile }
// Forge on NeoForge access transformers: the test mod forge-on-neoforge-access-transformer repackaged without its access
// transformer (the comparison run of startupBenchmarkForgeOnNeoForgeAccessTransformer) and with a line for a member only
// MinecraftForge's patches add (forgeOnNeoForgeAccessTransformerUnfit). Same classes and mods.toml otherwise.
fun forgeAccessTransformerVariant(name: String, accessTransformerFolder: File?) = tasks.register<Jar>(name) {
    val mod = modJars(":test-mods:forge-on-neoforge-access-transformer")
    inputs.files(mod)
    from(mod.elements.map { jars -> jars.map { zipTree(it) } }) {
        exclude("META-INF/MANIFEST.MF", "META-INF/accesstransformer.cfg")
    }
    if (accessTransformerFolder != null) {
        from(accessTransformerFolder)
    }
    archiveFileName.set("$name.jar")
    destinationDirectory.set(layout.buildDirectory.dir("plexus/forge-access-transformer-variants"))
}
val forgeAccessTransformerModWithout = forgeAccessTransformerVariant("forgeAccessTransformerModWithout", null)
val forgeAccessTransformerModUnfit = forgeAccessTransformerVariant(
    "forgeAccessTransformerModUnfit", rootProject.file("test-mods/forge-on-neoforge-access-transformer/src/unfit"))
fun dev.plexusmodloader.devtools.gradle.minecraft.VerifiedGameRunTask.runsNeoForge() {
    inputs.file(plexusAgentJar).withPropertyName("agentJar").withPathSensitivity(PathSensitivity.NONE)
    jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-javaagent:${plexusAgentJar.get().asFile.absolutePath}") })
    // -PplexusTransformDisable=<rule IDs or *> for diagnosing a rule that conflicts with NeoForge's patches.
    providers.gradleProperty("plexusTransformDisable").orNull?.let { systemProperty("plexus.transform.disable", it) }
    // -PmixinExport: Mixin writes every class it changed to .mixin.out/ in the run folder (diagnosis of the shared Mixin).
    if (providers.gradleProperty("mixinExport").isPresent) {
        systemProperty("mixin.debug.export", "true")
    }
    // -PmixinVerbose: Mixin logs its selection and every class it changes.
    if (providers.gradleProperty("mixinVerbose").isPresent) {
        systemProperty("mixin.debug.verbose", "true")
    }
}

// MinecraftForge through FML on Plexus Mod Loader (ADR-0021 G3d, G4): Forge with the forge-hello test mod, and Forge alone. Forge's installer, libraries and patched server jar are prepared once in the run folder's .plexus/forge/
// (network on the first run). Only Minecraft versions with a pinned Forge release (forge-releases.properties).
val forgeClassPath = configurations.create("forgeClassPath") {
    isCanBeConsumed = false
    isTransitive = false
}
dependencies {
    forgeClassPath(libs.forge.securemodules)
    forgeClassPath(libs.forge.unsafe)
    forgeClassPath(libs.forge.jarjar.filesystems)
    forgeClassPath(libs.forge.roimfs)
}
// SystemClassPathAgentTest (ADR-0024): child JVMs started with the built jar as Java agent, and through a manifest-only
// jar with Launcher-Agent-Class, append these four jars and must then list Forge's file systems.
tasks.test {
    val agentJar = tasks.jar.flatMap { it.archiveFile }
    val forgeJars = forgeClassPath
    inputs.file(agentJar).withPropertyName("agentJar").withPathSensitivity(PathSensitivity.NONE)
    inputs.files(forgeJars).withPropertyName("forgeFileSystemJars").withPathSensitivity(PathSensitivity.NAME_ONLY)
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf(
            "-Dplexus.agentJar=${agentJar.get().asFile.absolutePath}",
            "-Dplexus.forgeFileSystemJars=${forgeJars.files.joinToString(File.pathSeparator) { it.absolutePath }}",
        )
    })
}
if (minecraft == "26.2") {
    // Forge and a Forge mod on the game test server, which needs no EULA: FML loads Forge and forge_hello
    // (ServerModLoader), the mod's constructor and setup listener run and its item is registered, a world is created,
    // Mojang's always_pass test runs and the world is saved.
    scenarios.gameTest("forgeGameTest", modJars(":test-mods:forge-hello", ":test-mods:forge-at", ":test-mods:forge-mixin", native, attributionProbe)) {
        classpath(forgeClassPath)
        description = "Runs MinecraftForge and a Forge mod through Plexus Mod Loader on the game test server: Forge's mod loading, the mod's events and item, a world, a GameTest, saving."
        systemProperty("plexus.forge", "always")
        systemProperty("plexus.test.attributionProbe", "com.example.forgehello.ForgeHello")
        // -PplexusTransformDisable=<rule IDs or *> for diagnosing a rule that conflicts with Forge's patches.
        providers.gradleProperty("plexusTransformDisable").orNull?.let { systemProperty("plexus.transform.disable", it) }
        expectedOutput.addAll(
            "[Plexus Mod Loader] MinecraftForge 26.2-65.1.10 loads 3 Forge mod(s) itself on Plexus Mod Loader's game class loader",
            "[Plexus Mod Loader] Launching target 'plexusmodloader_server_gametest'",
            "Forge mod loading, version 65.1.10",
            "[forge_hello] Constructed by FML in module ",
            "[forge_hello] Common setup: item forge_hello:hello_item is registered",
            // The mod's META-INF/accesstransformer.cfg widens a private field and a private method of the game.
            "[forge_at] Mth.SIN has 65536 entries, debug flag MC_DEBUG_ACCESS_TRANSFORMER, SIN final: false",
            // Forge's Mixin applies the configuration the mod's manifest names (MixinConfigs).
            "[forge_mixin] tickServer @Inject ran; getServerModName() = ",
            "+forge_mixin",
            // FML loads the three Forge test mods; the Plexus mod is Plexus Mod Loader's (title screen counts).
            "[Plexus Mod Loader] Loaded mods per loader: 2 Plexus, 0 Fabric, 0 Quilt, 3 Forge",
            // Forge sets the server brand itself: Plexus Mod Loader's optional rule is off, reported without a warning.
            "[Plexus Mod Loader] MinecraftForge 26.2-65.1.10 patched the target of Plexus Mod Loader's optional rule plexus:server_brand; that rule is off",
            // FML's ModList answers for the Plexus mod too (ADR-0025); there is no Fabric mod here.
            "[forge_hello] ModList.isLoaded(\"fabric_lib\") = false",
            "[forge_hello] ModList.getModFileById(\"fabric_lib\") = null",
            "[forge_hello] Plexus mod minimal_native_mod: isLoaded = true; getModContainerById(\"fabric_lib\") present = false",
            nativeHello,
            // Forge's module location names the whole jar (jar:file:...!/); it is attributed to that jar (ADR-0055).
            "[attribution_probe] com.example.forgehello.ForgeHello: EXACT [forge_hello] loader=minecraftforge file=forge-hello-$testModVersion.jar",
        )
        expectedFiles.add("universe/gametestworld/level.dat")
    }
    // NeoForge and a NeoForge mod on the dedicated server (ADR-0026, N3): FML 11's own startup with Plexus Mod Loader's game
    // class loader defining its game layer; the mod's constructor and setup listener run and its item is registered,
    // then the server stops at the EULA check. Plexus Mod Loader does not accept the EULA.
    scenarios.gameTest("neoForgeServerBoot", modJars(":test-mods:neoforge-hello", native)) {
        description = "Starts NeoForge and a NeoForge mod through Plexus Mod Loader on the dedicated server: FML's mod loading, the mod's events and item, up to the EULA check."
        launchTarget = "dedicated_server"
        gameArgumentOverrides.set(listOf<String>())
        runsNeoForge()
        expectedOutput.set(listOf(
            "[Plexus Mod Loader] NeoForge 26.2.0.95 loads 1 NeoForge mod file(s) itself on Plexus Mod Loader's game class loader",
            "FML's FMLLoader: [create: buildTransformingLoader -> PlexusFml.buildTransformingLoader, runDiscovery: new ModsFolderLocator() -> PlexusFml.modsLocator()] (ADR-0026)",
            "module(s) defined by Plexus Mod Loader's game class loader",
            "[Plexus Mod Loader] Phase GAME_LAUNCH: NeoForge 26.2.0.95 starts the game",
            "You need to agree to the EULA in order to run the server",
        ))
    }
    // NeoForge, a NeoForge mod and Plexus Mods on Mojang's game test server (ADR-0026, N3/N6): FML constructs the mod and
    // registers its item, a world is created, Mojang's always_pass test runs and the world is saved. In production
    // NeoForge ticks game tests only in development (GameTestHooks.isGametestEnabled), under NeoForge's own launcher
    // too; the test harness mod ticks them (NEOFORGE_FULL_SUPPORT.md "N6").
    scenarios.gameTest(
        "neoForgeGameTest",
        modJars(":test-mods:neoforge-hello", ":test-mods:neoforge-gametest-harness", ":test-mods:neoforge-unmet", native, nativeLib, attributionProbe),
    ) {
        description = "Runs NeoForge and a NeoForge mod through Plexus Mod Loader on the game test server: FML's mod loading, the mod's events and item, a world, a GameTest, saving."
        runsNeoForge()
        systemProperty("plexus.test.attributionProbe", "com.example.neoforgehello.NeoForgeHello")
        expectedOutput.addAll(
            "[Plexus Mod Loader] NeoForge 26.2.0.95 loads 3 NeoForge mod file(s) itself on Plexus Mod Loader's game class loader",
            // A mod FML 11 would refuse is left out before FML starts, so the others still run.
            "[Plexus Mod Loader] PLEXUS-COMPAT-217 NeoForge mod neoforge_unmet (neoforge-unmet-$testModVersion.jar) is NOT loaded: it requires neoforge [27,), but 26.2.0.95 is installed; it requires not_installed_lib [1,), which is not installed",
            "[Plexus Mod Loader] NeoForge 26.2.0.95: 2 of 3 NeoForge mod file(s) meet their requirements; 1 left out (PLEXUS-COMPAT-217)",
            // The loading screens and the title screen tell the player, who may never read the log.
            "[Plexus Mod Loader] 1 mod(s) in the mods folder are NOT loaded: neoforge_unmet. Each one's reason is listed above",
            "[Plexus Mod Loader] Phase GAME_LAUNCH: NeoForge 26.2.0.95 starts the game",
            "[neoforge_hello] Constructed by FML in module neoforge_hello (neoforge_hello)",
            "[neoforge_hello] Common setup: item neoforge_hello:hello_item is registered",
            "[neoforge_hello] ModList.isLoaded(\"neoforge\") = true",
            // FML's ModList answers for the Plexus Mods too (ADR-0025); a mod container stays FML's own.
            "[Plexus Mod Loader] FML's ModList [getModFileById, isLoaded] also answers for 3 Plexus Mod(s) and other loaders' mod(s) (ADR-0025)",
            "[neoforge_hello] Plexus Mod native_lib: isLoaded = true; getModFileById = Native Library 2.1.0 (mod native_lib); getModContainerById present = false",
            "[neoforge_hello] ModList.isLoaded(\"not_installed_lib\") = false; getModFileById = null",
            // No Fabric or Quilt mods run: as under NeoForge, Fabric Loader's API is not there for mods that look.
            "[neoforge_hello] Fabric Loader API visible: false",
            "[neoforge_hello] own jar contents: ",
            // FML runs the two NeoForge mods that meet their requirements; Plexus Mod Loader the three Plexus Mods.
            "[Plexus Mod Loader] Loaded mods per loader: 3 Plexus, 0 Fabric, 0 Quilt, 0 Forge, 2 NeoForge",
            "[neoforge_gametest_harness] NeoForge runs in production and does not tick game tests; the harness ticks them",
            // A Plexus Mod sees the mods FML runs (GameHost.mods(), ADR-0025).
            "[native_lib] sees neoforge_hello: neoforge 1.0.0",
            // A class FML's mod defines on Plexus Mod Loader's game class loader is attributed to its jar (ADR-0055).
            "[attribution_probe] com.example.neoforgehello.NeoForgeHello: EXACT [neoforge_hello] loader=neoforge file=neoforge-hello-$testModVersion.jar",
            nativeHello,
            "All 1 required tests passed",
        )
        expectedFiles.add("universe/gametestworld/level.dat")
    }
    // Forge on NeoForge, F-N1 (docs/plans/FORGE_ON_NEOFORGE.md, experimental, off by default): with
    // -Dplexus.forgeOnNeoForge=on and Forge and NeoForge mods together, NeoForge hosts the game, its mod runs, and the
    // Forge mod is left out with PLEXUS-COMPAT-229 instead of Forge hosting it. Since ADR-0051 38 forge-hello runs on
    // NeoForge, so the mod left out is one whose mixin does not fit NeoForge's game.
    scenarios.gameTest(
        "forgeOnNeoForgeDiagnosed",
        modJars(
            ":test-mods:neoforge-hello",
            ":test-mods:neoforge-gametest-harness",
            ":test-mods:forge-on-neoforge-constant-unfit",
            native,
        ),
    ) {
        description = "Forge on NeoForge (F-N1): with -Dplexus.forgeOnNeoForge=on, NeoForge hosts a game with a Forge mod and a NeoForge mod; the Forge mod is diagnosed (PLEXUS-COMPAT-229) and left out."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "[Plexus Mod Loader] PLEXUS-COMPAT-229 1 Forge mod file(s) are NOT loaded: NeoForge hosts the game",
            "PLEXUS-COMPAT-229 [blocking] Forge on NeoForge: NeoForge hosts the game, and this MinecraftForge mod is not loaded due to: ",
            "[Plexus Mod Loader] Phase GAME_LAUNCH: NeoForge 26.2.0.95 starts the game",
            "[neoforge_hello] Constructed by FML in module neoforge_hello (neoforge_hello)",
            nativeHello,
            "All 1 required tests passed",
        )
        unexpectedOutput.addAll("PLEXUS-COMPAT-221", "loads 1 Forge mod(s) itself")
        expectedFiles.add("universe/gametestworld/level.dat")
    }
    // Forge on NeoForge, F-N2: a Forge mod that uses only @Mod, FMLJavaModLoadingContext, its mod bus group and
    // FMLCommonSetupEvent runs on NeoForge: FML reads its mods.toml through Plexus Mod Loader's reader, constructs it with
    // Forge's own FMLModContainer (Forge's API jars among NeoForge's loader libraries) and passes FMLCommonSetupEvent on.
    // forge-hello, which also reads Forge's ModList and its own mod file, runs too since ADR-0051 38; a mod whose mixin
    // does not fit NeoForge's game stays left out (229).
    scenarios.gameTest(
        "forgeOnNeoForgeHello",
        modJars(
            ":test-mods:neoforge-hello",
            ":test-mods:neoforge-gametest-harness",
            ":test-mods:forge-on-neoforge-hello",
            ":test-mods:forge-hello",
            ":test-mods:forge-on-neoforge-constant-unfit",
            native,
        ),
    ) {
        description = "Forge on NeoForge (F-N2): by default on this Minecraft version, NeoForge's FML constructs a Forge mod that uses only @Mod, its mod bus and FMLCommonSetupEvent with Forge's own FMLModContainer, and forge-hello, which also reads Forge's ModList; a mod whose mixin does not fit is left out (PLEXUS-COMPAT-229)."
        runsNeoForge()
        expectedOutput.addAll(
            "[Plexus Mod Loader] Forge on NeoForge: ",
            "[Plexus Mod Loader] PLEXUS-COMPAT-229 1 Forge mod file(s) are NOT loaded: NeoForge hosts the game",
            "@ModifyConstant constant 17.0 is not in",
            "[Plexus Mod Loader] Phase GAME_LAUNCH: NeoForge 26.2.0.95 starts the game",
            "[neoforge_hello] Constructed by FML in module neoforge_hello (neoforge_hello)",
            "[forge_on_neoforge_hello] constructed in module ",
            "[forge_on_neoforge_hello] FMLCommonSetupEvent received",
            // ADR-0051 38: forge-hello reads Forge's ModList and finds no file for a mod that is not there.
            "[forge_hello] Common setup: item forge_hello:hello_item is registered",
            "[forge_hello] ModList.getModFileById(\"fabric_lib\") = null",
            nativeHello,
            "All 1 required tests passed",
        )
        unexpectedOutput.add("PLEXUS-COMPAT-221")
        expectedFiles.add("universe/gametestworld/level.dat")
    }
    // With the setting but NeoForge turned off (as when NeoForge cannot host the game): MinecraftForge hosts it as without
    // the setting, so the Forge mod still runs and the NeoForge mod is left out (221).
    scenarios.gameTest(
        "forgeOnNeoForgeFallback",
        modJars(":test-mods:neoforge-hello", ":test-mods:forge-hello", native),
    ) {
        classpath(forgeClassPath)
        description = "Forge on NeoForge (F-N1): with NeoForge turned off, MinecraftForge hosts the game as with -Dplexus.forgeOnNeoForge=off."
        systemProperty("plexus.forgeOnNeoForge", "on")
        systemProperty("plexus.neoforge", "off")
        expectedOutput.addAll(
            "[Plexus Mod Loader] NeoForge cannot host this game, so MinecraftForge runs it as it does with -Dplexus.forgeOnNeoForge=off.",
            "[Plexus Mod Loader] PLEXUS-COMPAT-221 1 NeoForge mod file(s) are NOT loaded",
            "[forge_hello] Constructed by FML in module ",
            nativeHello,
        )
        unexpectedOutput.addAll("PLEXUS-COMPAT-229", "[neoforge_hello] Constructed by FML")
    }
    // The same mods with the setting off: Forge hosts the game, and the NeoForge mod is left out (221).
    scenarios.gameTest(
        "forgeBesideNeoForge",
        modJars(":test-mods:neoforge-hello", ":test-mods:forge-hello", native),
    ) {
        classpath(forgeClassPath)
        description = "With -Dplexus.forgeOnNeoForge=off, MinecraftForge hosts a game with a Forge mod and a NeoForge mod; the NeoForge mod is left out (PLEXUS-COMPAT-221)."
        systemProperty("plexus.forgeOnNeoForge", "off")
        expectedOutput.addAll(
            "[Plexus Mod Loader] PLEXUS-COMPAT-221 1 NeoForge mod file(s) are NOT loaded",
            "Forge mod loading, version 65.1.10",
            "[forge_hello] Constructed by FML in module ",
            nativeHello,
        )
        unexpectedOutput.addAll("PLEXUS-COMPAT-229", "[neoforge_hello] Constructed by FML")
    }
    // NeoForge mods, Fabric mods and Plexus Mods in one game (ADR-0026 30, 31): one Mixin (Fabric's) serves NeoForge's and
    // Fabric's mods, FML does not start its own, Fabric mods register from onInitialize with NeoForge's registries open,
    // and each loader's mod list answers for the others' mods.
    scenarios.gameTest(
        "neoForgeFabricGameTest",
        modJars(
            ":test-mods:neoforge-hello", ":test-mods:neoforge-mixin", ":test-mods:neoforge-gametest-harness",
            native, nativeLib, fabric, ":test-mods:fabric-mixin", ":test-mods:fabric-api-user", fabricLib,
            ":test-mods:fabric-registry", ":test-mods:multi-loader-fallback",
            ":test-mods:fabric-twin", ":test-mods:neoforge-twin", ":test-mods:fabric-twin-user",
        ),
    ) {
        description = "Runs NeoForge mods, Fabric mods and Plexus Mods together through Plexus Mod Loader on the game test server: one Mixin serves NeoForge's and Fabric's mods (ADR-0026 30)."
        runsNeoForge()
        expectedOutput.addAll(
            "NeoForge mod file(s) and 7 Fabric or Quilt mod(s) run together; one Mixin serves both (ADR-0026 30)",
            "[Plexus Mod Loader] NeoForge 26.2.0.95 loads 5 NeoForge mod file(s) itself on Plexus Mod Loader's game class loader",
            "FML's Mixin: [createClassProcessorSet: MixinFacade.getClassProcessor() -> PlexusFml.mixinClassProcessor, loadPlugins: its plugin files through PlexusFml.withoutForeignFabricLoader] (ADR-0026 30)",
            "is left out of the game layer: NeoForge's mods use the MixinExtras of the Mixin that Fabric mods share (ADR-0026 30)",
            "Mixin configuration(s) of NeoForge's mods and libraries for the Mixin Fabric or Quilt mods share; FML's own Mixin does not start (ADR-0026 30)",
            "share Fabric's Mixin",
            "[Plexus Mod Loader] Loaded mods per loader: 2 Plexus, 7 Fabric, 0 Quilt, 0 Forge, 4 NeoForge",
            "[neoforge_hello] Constructed by FML in module neoforge_hello (neoforge_hello)",
            "[neoforge_hello] Common setup: item neoforge_hello:hello_item is registered",
            // With Fabric mods in the game, Fabric Loader's API is there, as under Sinytra Connector.
            "[neoforge_hello] Fabric Loader API visible: true",
            "[neoforge_hello] Plexus Mod native_lib: isLoaded = true; getModFileById = Native Library 2.1.0 (mod native_lib); getModContainerById present = false",
            // Both loaders' Mixin configurations change the same NeoForge-patched methods of MinecraftServer; the
            // NeoForge mod's configuration that needs a missing mod is not applied, as under FML.
            "[neoforge_mixin] tickServer @Inject ran; getServerModName() = neoforge+fabric_mixin; MixinExtras @ModifyReturnValue: getServerVersion() = 26.2+neoforge_mixin",
            "[fabric_mixin] tickServer @Inject ran; getServerModName() = neoforge+fabric_mixin",
            "Mixin config neoforge_mixin.absent.mixins.json from jar(",
            "[fabric_mixin] @ModifyArg on a mod class: sum = 32; MixinExtras @WrapOperation: product = 200",
            // A Fabric mod registers an item from onInitialize; NeoForge's registries are open for it, and the item is
            // still there after NeoForge's own registration and freezing.
            "[fabric_registry] onInitialize registered item fabric_registry:fabric_item (raw id assigned: true)",
            "[fabric_registry] first server tick: item fabric_registry:fabric_item in the registry: true",
            // Freezing again after the Fabric mods' registration bakes the block registry a second time, and NeoForge's
            // bake appends every block state to the state ID map: the IDs then ran past the state count (32366 states,
            // highest ID 64731 on 26.2) until NeoForgeRegistryOpening applied NeoForge's frozen snapshot again.
            "[fabric_registry] first server tick: every block state ID is below the state count: true",
            // A jar built for both whose NeoForge side FML would refuse runs by its Fabric metadata (ADR-0026 35).
            "PLEXUS-COMPAT-217 NeoForge mod multi_loader_fallback (multi-loader-fallback-$testModVersion.jar) is NOT loaded: it requires neoforge [99,)",
            "does not run multi-loader-fallback-$testModVersion.jar, which is built for FABRIC too; the FABRIC bridge runs it",
            "[multi_loader_fallback] Fabric side initialised: NeoForge refused the NeoForge side",
            // The same mod built for both loaders under IDs each loader spells its way (Cloth Config: cloth-config,
            // cloth_config): NeoForge's build runs, the Fabric build is left out, and NeoForge's build meets the Fabric
            // mods that need it (ADR-0026 37). Both builds' initialisation would register the same configuration.
            "PLEXUS-COMPAT-139 Fabric mod twin-mod (fabric-twin-$testModVersion.jar) is NOT loaded: NeoForge ",
            "loads its own build of it as twin_mod (the same ID as NeoForge spells it), and the two builds cannot run in one game",
            "mods that need twin-mod or twin-mod-api use NeoForge ",
            "[twin_mod] config example registered by the NeoForge build",
            "[twin_mod] config twin_user registered by the Fabric twin user's build",
            "[twin_user] isModLoaded(\"twin-mod\") = true; isModLoaded(\"twin-mod-api\") = true",
            "[native_lib] sees fabric_lib: fabric 1.2.0",
            "[native_lib] sees neoforge_hello: neoforge 1.0.0",
            nativeHello,
            fabricHello,
            "All 1 required tests passed",
        )
        // The NeoForge side FML refuses runs by its Fabric metadata, and NeoForge's build stands in for the Fabric twin:
        // neither is missing.
        unexpectedOutput.add("mod(s) in the mods folder are NOT loaded")
        unexpectedOutput.addAll("PLEXUS-COMPAT-216", "fml.modloadingissue.mixin", "registered by the Fabric build", "already registered", "optional integration: com.example.twin.TwinConfig")
        expectedFiles.add("universe/gametestworld/level.dat")
    }
    scenarios.gameTest("forgeFabricGameTest",modJars(":test-mods:forge-hello", ":test-mods:forge-at", ":test-mods:forge-mixin", native, fabric, ":test-mods:fabric-mixin", ":test-mods:fabric-api-user", ":test-mods:fabric-library", ":test-mods:native-library")) {
        classpath(forgeClassPath)
        description = "Runs Forge mods, Fabric mods and Plexus mods together through Plexus Mod Loader on the game test server: one Mixin serves Forge and Fabric mods (ADR-0021 G8)."
        expectedOutput.addAll(
            "Forge mod(s) and 4 Fabric mod(s) run together; one Mixin serves both",
            "[Plexus Mod Loader] Loaded mods per loader: 2 Plexus, 4 Fabric, 0 Quilt, 3 Forge",
            "[Plexus Mod Loader] Mixin: 1 configuration(s) from 1 MinecraftForge mod(s) share Fabric's Mixin",
            "Forge mod loading, version 65.1.10",
            "[forge_hello] Common setup: item forge_hello:hello_item is registered",
            "[forge_at] Mth.SIN has 65536 entries, debug flag MC_DEBUG_ACCESS_TRANSFORMER, SIN final: false",
            // Both loaders' Mixin configurations change the same method of MinecraftServer (Forge-patched).
            "[forge_mixin] tickServer @Inject ran; getServerModName() = forge+fabric_mixin",
            "[fabric_mixin] tickServer @Inject ran; getServerModName() = forge+fabric_mixin",
            "[fabric_mixin] @ModifyArg on a mod class: sum = 32; MixinExtras @WrapOperation: product = 200",
            "[fabric_mixin] extend-enum: Difficulty.PLEXUS_MIXIN_TEST is an enum constant: true",
            "[fabric_api_user] Plexus Mod native_lib 2.1.0 is loaded: true",
            // Each loader's mod list answers for the other loaders' mods (ADR-0025): FML's ModList for Fabric and
            // Plexus mods (a provided ID too, but no ModContainer), Fabric Loader for Forge mods (no resource roots: Forge
            // serves their resources).
            "[forge_hello] ModList.isLoaded(\"fabric_lib\") = true",
            "[forge_hello] ModList.getModFileById(\"fabric_lib\") = Fabric Library 1.2.0 (mod fabric_lib)",
            "[forge_hello] ModList.getModFileById(\"fabric_lib_alias\") = mod fabric_lib",
            "[forge_hello] Plexus mod minimal_native_mod: isLoaded = true; getModContainerById(\"fabric_lib\") present = false",
            "[fabric_api_user] Forge mod forge_hello is loaded: true (minecraftforge 1.0.0, 0 root path(s))",
            // And a Plexus Mod's ModContext.mods() for both.
            "[native_lib] sees fabric_lib: fabric 1.2.0",
            "[native_lib] sees forge_hello: minecraftforge 1.0.0",
            nativeHello,
            fabricHello,
            "All 1 required tests passed",
        )
        expectedFiles.add("universe/gametestworld/level.dat")
    }
    scenarios.gameTest("forgeServerBoot", files()) {
        classpath(forgeClassPath)
        description = "Starts MinecraftForge alone through Plexus Mod Loader: FML's boot, plugin and game layers, the server up to the EULA check."
        launchTarget = "dedicated_server"
        gameArgumentOverrides.set(listOf<String>())
        systemProperty("plexus.forge", "always")
        expectedOutput.set(listOf(
            "[Plexus Mod Loader] MinecraftForge 26.2-65.1.10 loads 0 Forge mod(s) itself on Plexus Mod Loader's game class loader",
            "[Plexus Mod Loader] FML's game layer:",
            "[Plexus Mod Loader] Phase GAME_LAUNCH: MinecraftForge 26.2-65.1.10 starts the game",
            "You need to agree to the EULA in order to run the server",
        ))
    }
}

// MinecraftForge alone on every supported version (ADR-0021): Forge's own mod loading, a world, a game test, saving. The
// Forge test mods above are built against the 26.2 release.
scenarios.gameTest("forgeWorldTest", files()) {
    classpath(forgeClassPath)
    description = "Runs MinecraftForge alone through Plexus Mod Loader on the game test server of the selected Minecraft version."
    systemProperty("plexus.forge", "always")
    expectedOutput.addAll(
        "[Plexus Mod Loader] FML's game layer:",
        "Forge mod loading, version ",
        "All 1 required tests passed",
        worldsSavedLine,
    )
}

// A Plexus Mod that adds and removes biome features on MinecraftForge. Forge's patch gives ChunkGenerator.featuresPerStep a
// type of its own, and the world stopped loading when the game layer wrote the game's kind of index into it.
scenarios.gameTest("nativeShowcaseOnForge", modJars(":examples:native-showcase-mod")) {
    classpath(forgeClassPath)
    description = "Runs a Plexus Mod that changes biome features on MinecraftForge, on the game test server of the selected Minecraft version."
    systemProperty("plexus.forge", "always")
    gameArgumentOverrides.set(
        listOf("--universe", "universe", "--tests", "native_showcase:entity_joined_world_fires"),
    )
    expectedOutput.addAll("Forge mod loading, version ", "All 1 required tests passed")
    unexpectedOutput.add("PLEXUS-WORLDGEN-003")
}


// Exercise Forge 26.3's Prediction-based selected-slot toss and the cancellable event on a real game server.
if (minecraft == "26.3") {
    scenarios.gameTest("forgeDropTest", modJars(":test-mods:forge-hello")) {
        classpath(forgeClassPath)
        description = "Checks normal and cancelled player item tosses through the real Forge 26.3 game host."
        systemProperty("plexus.test.forgeDrop", "true")
        systemProperty("plexus.forge", "always")
        expectedOutput.addAll(
            "Forge mod loading, version 66.1.13",
            "[forge_drop_probe] normal toss spawned one item; cancelled toss spawned none",
            "All 1 required tests passed",
            worldsSavedLine,
        )
    }

    val puzzlesDropMods = providers.gradleProperty("plexusPuzzlesDropMods").orNull
    if (puzzlesDropMods != null) {
        scenarios.gameTest("forgePuzzlesDropTest", modJars(":test-mods:forge-hello") + fileTree(puzzlesDropMods) {
            include("*.jar")
        }) {
            classpath(forgeClassPath)
            description = "Verifies the actual Puzzles Lib Fabric item-toss callback beside Forge 26.3."
            systemProperty("plexus.test.forgeDrop", "true")
            systemProperty("plexus.test.puzzlesDrop", "true")
            systemProperty("plexus.forge", "always")
            expectedOutput.addAll(
                "[forge_drop_probe] Puzzles Lib cancelled before Forge toss",
                "All 1 required tests passed",
                worldsSavedLine,
            )
        }
    }

}

// NeoForge on every supported version (ADR-0026, N10): NeoForge's own mod loading with only the game test harness (built
// against 26.2's NeoForge, but asking for NeoForge 26.1 or newer), a world, a game test, saving.
// NeoForge 21.1 and 20.4 (FML 4 on ModLauncher, ADR-0043) have no harness build: NeoForge alone, as forgeWorldTest runs Forge.
val neoForgeOnModLauncher = minecraft == "1.21.1" || minecraft == "1.20.4"
scenarios.gameTest("neoForgeWorldTest", if (neoForgeOnModLauncher) modJars(":test-mods:neoforge-fml4-hello") else modJars(":test-mods:neoforge-gametest-harness")) {
    description = "Runs NeoForge with the game test harness through Plexus Mod Loader on the game test server of the selected Minecraft version."
    runsNeoForge()
    if (neoForgeOnModLauncher) {
        expectedOutput.addAll(
            "[Plexus Mod Loader] FML's game layer:",
            "[neoforge_fml4_hello] constructed by FML",
            "All 1 required tests passed",
            worldsSavedLine,
        )
    } else {
        expectedOutput.addAll(
            "NeoForge mod file(s) itself on Plexus Mod Loader's game class loader",
            "[Plexus Mod Loader] FML ",
            "[neoforge_gametest_harness] NeoForge runs in production and does not tick game tests; the harness ticks them",
            "All 1 required tests passed",
            worldsSavedLine,
        )
    }
}

// A Plexus Mod with data reload listeners beside NeoForge on 1.21.11 and 26.x (ADR-0026 44): NeoForge builds its server
// reload event from the game's listeners and stops on any it does not know as vanilla, so the host adds the Plexus
// listener through the event. native-reload-listener reads data files and has no channels, which NeoForge 21.11 refuses
// (PLEXUS-COMPAT-234); native-showcase, on 26.x, has channels and reads files of two directories.
if (minecraft == "1.21.11" || minecraft.startsWith("26.")) {
    val showcase = minecraft.startsWith("26.")
    scenarios.gameTest(
        "neoForgePlexusReloadListeners",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:native-reload-listener") +
            (if (showcase) modJars(":examples:native-showcase-mod") else files()),
    ) {
        description = "Runs NeoForge with Plexus Mods that read data files on reload through Plexus Mod Loader on the game test server: their listener goes through NeoForge's reload event."
        runsNeoForge()
        expectedOutput.addAll(
            "[Plexus Mod Loader] NeoForge's server reload got the reload listener of Plexus mods as plexus:mod_data_files",
            "[native_reload_listener] Loaded 1 note file(s)",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        if (showcase) {
            expectedOutput.addAll("[native_showcase] Loaded 2 showcase message(s)", "[native_showcase] Loaded 1 banner file(s)")
        }
        unexpectedOutput.add("was added via mixin before the AddReloadListenerEvent")
    }
}

// Forge on NeoForge, F-N2 on each 26.x version (ADR-0051): with -Dplexus.forgeOnNeoForge=on, NeoForge's FML constructs the Forge
// mod forge-on-neoforge-hello (Forge's API only, no game classes) with Forge's own FMLModContainer, next to the NeoForge game
// test harness, and passes FMLCommonSetupEvent on.
if (minecraft.startsWith("26.")) {
    scenarios.gameTest(
        "forgeOnNeoForgeWorldTest",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-hello"),
    ) {
        description = "Forge on NeoForge (F-N2): with -Dplexus.forgeOnNeoForge=on, NeoForge constructs a Forge mod that uses only @Mod, its mod bus and FMLCommonSetupEvent on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "[Plexus Mod Loader] Forge on NeoForge: ",
            "[forge_on_neoforge_hello] constructed in module forge_on_neoforge_hello",
            "[forge_on_neoforge_hello] FMLCommonSetupEvent received",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.add("PLEXUS-COMPAT-229")
    }
    // The same on the dedicated server: FML finds the Forge mod through Plexus Mod Loader's reader and lists it with the
    // NeoForge mod; NeoForge 26.x checks the EULA before it constructs mods, so the server stops there, and the construction
    // is what forgeOnNeoForgeWorldTest shows. Plexus Mod Loader does not accept the EULA.
    scenarios.gameTest(
        "forgeOnNeoForgeServerBoot",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-hello"),
    ) {
        description = "Forge on NeoForge (F-N2): with -Dplexus.forgeOnNeoForge=on, NeoForge's FML finds and lists a Forge mod on the dedicated server, up to the EULA check."
        launchTarget = "dedicated_server"
        gameArgumentOverrides.set(listOf<String>())
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.set(listOf(
            "[Plexus Mod Loader] Forge on NeoForge: ",
            "Forge on NeoForge Hello 1.0.0 (forge_on_neoforge_hello)",
            "NeoForge GameTest Harness 1.0.0 (neoforge_gametest_harness)",
            "You need to agree to the EULA in order to run the server",
        ))
        unexpectedOutput.add("PLEXUS-COMPAT-229")
    }
    // Forge on NeoForge, ADR-0051 169 and 170: block entity capabilities both ways, and biome and loot modifiers.
    scenarios.gameTest(
        "forgeOnNeoForgeCapabilities",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-capabilities"),
    ) {
        description = "Forge on NeoForge: a Forge mod fills vanilla's chest and a hopper empties a Forge mod's block entity through NeoForge's item capability; a Forge capability is saved with its block entity; Forge biome and loot modifiers apply, on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "[forge_on_neoforge_capabilities] chest: simulated left 0 with 0 stored, inserted left 0 with 5 stored",
            "[forge_on_neoforge_capabilities] note: first new, loaded kept",
            "[forge_on_neoforge_capabilities] note of a removed chest: absent",
            "[forge_on_neoforge_capabilities] hopper: moved true, 1 apple(s) in it, 2 left above, energy false",
            "[forge_on_neoforge_capabilities] the mod's own invalidateCaps ran: true",
            // As much arrives as was agreed to, also when slots or sides share one store (ADR-0051 172).
            "[forge_on_neoforge_capabilities] two slots of one room: agreed to 8, hold 8",
            "[forge_on_neoforge_capabilities] two slots that show one stack of 10: gave 10, 0 left",
            "[forge_on_neoforge_capabilities] two sides of one room: agreed to 8, hold 8",
            "[forge_on_neoforge_capabilities] a slot that gives dirt for stone: agreed to 5, 10 left, 0 moved",
            "[forge_on_neoforge_capabilities] 30 transactions between two blocks with 99 items: 99 to 99 in all, 76 in the second",
            // The modifier in unlisted.json, which would add an emerald, is in no list.
            "[forge_on_neoforge_capabilities] loot of dirt: diamond, dirt",
            "[forge_on_neoforge_capabilities] temperature of the plains: 1.75",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.addAll("PLEXUS-COMPAT-229", " agreed to give ", " agreed to take ")
    }
    // Forge on NeoForge, F-N3: the Forge events NeoForge's are passed on as (ForgeEventPairs), through each event's own
    // bus: lifecycle events on the mod bus, server lifecycle, tick and command events, and a cancelled EntityJoinLevelEvent
    // that keeps the entity out of NeoForge's level while an untagged one joins.
    scenarios.gameTest(
        "forgeOnNeoForgeEvents",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-events"),
    ) {
        description = "Forge on NeoForge (F-N3): with -Dplexus.forgeOnNeoForge=on, a Forge mod gets the Forge lifecycle, server, tick, command and entity join events NeoForge's are passed on as, and cancels an entity's join, on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "Forge on NeoForge: 22 NeoForge game event(s) passed on to Forge mods (experimental, F-N3)",
            "[forge_on_neoforge_events] constructed",
            "[forge_on_neoforge_events] FMLConstructModEvent received",
            "[forge_on_neoforge_events] FMLDedicatedServerSetupEvent received",
            "[forge_on_neoforge_events] FMLLoadCompleteEvent received",
            "[forge_on_neoforge_events] InterModComms greeting from the enqueue stage received",
            "[forge_on_neoforge_events] work queued in common setup ran 1 time(s) received",
            "[forge_on_neoforge_events] RegisterCommandsEvent received",
            "Forge on NeoForge: NeoForge's server reload listener event passed on to Forge mods (experimental, F-N3)",
            "[forge_on_neoforge_events] AddReloadListenerEvent received",
            "Forge on NeoForge: 1 Forge reload listener(s) added to NeoForge's server reload",
            "[forge_on_neoforge_events] reload listener applied: prepared received",
            "[forge_on_neoforge_events] ServerStartingEvent received",
            "[forge_on_neoforge_events] ServerStartedEvent received",
            "[forge_on_neoforge_events] command /forge_on_neoforge_events registered: true",
            "[forge_on_neoforge_events] EntityJoinLevelEvent: tagged entity joined false, untagged entity joined true",
            // ADR-0051 84: a Forge capability of an entity, saved, loaded and invalidated with it.
            "[forge_on_neoforge_events] entity capability: first new, loaded kept, registered true",
            "[forge_on_neoforge_events] capability of a removed entity: absent",
            "[forge_on_neoforge_events] ServerTickEvent.Pre received",
            "[forge_on_neoforge_events] ServerTickEvent.Post received",
            "[forge_on_neoforge_events] LevelTickEvent.Pre on SERVER received",
            "[forge_on_neoforge_events] LevelTickEvent.Post on SERVER received",
            "[forge_on_neoforge_events] PlayerLoggedInEvent for forge_mock received",
            "[forge_on_neoforge_events] PlayerTickEvent.Pre on SERVER received",
            "[forge_on_neoforge_events] PlayerTickEvent.Post on SERVER received",
            "[forge_on_neoforge_events] PlayerChangedDimensionEvent from minecraft:overworld to minecraft:the_nether received",
            "[forge_on_neoforge_events] PlayerRespawnEvent (end conquered false) received",
            "[forge_on_neoforge_events] PlayerLoggedOutEvent for forge_mock received",
            // ADR-0051 61: the result, block use and item use Forge's listener set are written back to NeoForge's event.
            "[forge_on_neoforge_events] RightClickBlock: cancelled click returned FAIL true, stone placed with the item denied false, left alone true",
            "[forge_on_neoforge_events] mock player journey done",
            // F-N6: server about to start, level load and unload, and the clone of the respawned mock player.
            "[forge_on_neoforge_events] ServerAboutToStartEvent (server present true) received",
            "[forge_on_neoforge_events] LevelEvent.Load (level present true) received",
            "[forge_on_neoforge_events] PlayerEvent.Clone (was death true, original forge_mock) received",
            "All 1 required tests passed",
            worldsSavedLine,
            "[forge_on_neoforge_events] ServerStoppingEvent received",
            "[forge_on_neoforge_events] LevelEvent.Unload (level present true) received",
            "[forge_on_neoforge_events] ServerStoppedEvent received",
        )
        // The client tick, render and client player network events are passed on in a client game only.
        unexpectedOutput.addAll(
            "PLEXUS-COMPAT-229",
            "on CLIENT received",
            "ClientTickEvent.Pre received",
            "RenderTickEvent.Pre received",
            "ClientPlayerNetworkEvent",
        )
    }
    // Forge on NeoForge, F-N4: a Forge mod registers a block (vanilla registry key) and its block item (a key of
    // ForgeRegistries.Keys) with Forge's DeferredRegister, and a sound event (a registry without intrusive holders);
    // NeoForge's RegisterEvent for each registry is passed on as Forge's, and once the server has started the mod finds them
    // in the game's registries and places the block.
    scenarios.gameTest(
        "forgeOnNeoForgeContent",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-content"),
    ) {
        description = "Forge on NeoForge (F-N4): with -Dplexus.forgeOnNeoForge=on, a Forge mod registers a block and its block item with Forge's DeferredRegister through NeoForge's registry events, and finds and places them, on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "[forge_on_neoforge_content] constructed",
            "[forge_on_neoforge_content] block registered: true, block item registered: true, block placed: true",
            "[forge_on_neoforge_content] sound event registered: true",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.add("PLEXUS-COMPAT-229")
    }
    // Forge on NeoForge, F-N4: a Forge mod registers an item with a DeferredRegister made from ForgeRegistries.ITEMS and
    // looks things up in the game's registries through ForgeRegistries, whose fields the host makes views of them.
    scenarios.gameTest(
        "forgeOnNeoForgeRegistries",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-registries"),
    ) {
        description = "Forge on NeoForge (F-N4): with -Dplexus.forgeOnNeoForge=on, a Forge mod registers an item through ForgeRegistries.ITEMS and looks up the game's registries through ForgeRegistries, on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "[forge_on_neoforge_registries] constructed",
            "[forge_on_neoforge_registries] item registered through ForgeRegistries.ITEMS: true",
            "[forge_on_neoforge_registries] game blocks through ForgeRegistries.BLOCKS: true",
            "[forge_on_neoforge_registries] values, keys and iteration through ForgeRegistries: true",
            "[forge_on_neoforge_registries] holders through ForgeRegistries: true",
            // Data pack registries are not built in; the defaulted ones are those Forge's GameData gives a default.
            "[forge_on_neoforge_registries] ForgeRegistries fields without a game registry: [BIOMES, PAINTING_VARIANTS]",
            "[forge_on_neoforge_registries] ForgeRegistries fields with a default key: [BLOCKS, CHUNK_STATUS," +
                " ENTITY_TYPES, FLUIDS, ITEMS, MEMORY_MODULE_TYPES, SENSOR_TYPES, VILLAGER_PROFESSIONS]",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.add("PLEXUS-COMPAT-229")
    }
    // Forge on NeoForge (ADR-0051 57): Forge's new registry events from NeoForge's, posted once each; the mod adds two
    // data pack registries, one synced, whose entries come from its data. MinecraftForge itself gives the first line
    // (forgeNewRegistries, 26.2).
    val newRegistriesLines = listOf(
        "[forge_on_neoforge_new_registries] NewRegistryEvent listener calls: 1, DataPackRegistryEvent.NewRegistry listener calls: 1",
        "[forge_on_neoforge_new_registries] data pack registry entry: from data, synced data pack registry entry: synced from data",
    )
    scenarios.gameTest(
        "forgeOnNeoForgeNewRegistries",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-new-registries"),
    ) {
        description = "Forge on NeoForge (ADR-0051 57): with -Dplexus.forgeOnNeoForge=on, a Forge mod listens to Forge's NewRegistryEvent and DataPackRegistryEvent.NewRegistry and adds two data pack registries, on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(newRegistriesLines)
        expectedOutput.addAll("All 1 required tests passed", worldsSavedLine)
        unexpectedOutput.add("PLEXUS-COMPAT-229")
    }
    if (minecraft == "26.2") {
        scenarios.gameTest("forgeNewRegistries", modJars(":test-mods:forge-on-neoforge-new-registries")) {
            classpath(forgeClassPath)
            description = "Runs MinecraftForge through Plexus Mod Loader on the game test server with a Forge mod that listens to Forge's NewRegistryEvent and DataPackRegistryEvent.NewRegistry and adds two data pack registries (the reference for forgeOnNeoForgeNewRegistries)."
            systemProperty("plexus.forge", "always")
            // Both listeners run once and both registries exist on MinecraftForge too, but its game test server finds
            // neither entry of the mod's data (2026-12-06, cause not looked into), where NeoForge finds both.
            expectedOutput.addAll(
                newRegistriesLines.first(),
                "[forge_on_neoforge_new_registries] data pack registry entry: missing, synced data pack registry entry: missing",
                worldsSavedLine,
            )
        }
    }
    // Forge on NeoForge, F-N5: overrides of the methods Forge's extension interfaces add to game classes. One mod's item
    // overrides IForgeItem.getEntityLifespan, which NeoForge's IItemExtension has too: it runs, and NeoForge's game calls
    // the override when it makes an item entity. The other's overrides IForgeItem.onEntitySwing(ItemStack, LivingEntity),
    // which NeoForge's game does not have: the link check leaves it out before it runs, naming the override.
    scenarios.gameTest(
        "forgeOnNeoForgeExtensions",
        modJars(
            ":test-mods:neoforge-gametest-harness",
            ":test-mods:forge-on-neoforge-extension-override",
            ":test-mods:forge-on-neoforge-extension-unfit",
        ),
    ) {
        description = "Forge on NeoForge (F-N5): with -Dplexus.forgeOnNeoForge=on, a Forge mod overriding a Forge extension method NeoForge's game also has runs and is called, and one overriding a Forge-only extension method is left out (PLEXUS-COMPAT-229), on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "[forge_on_neoforge_extension_override] constructed",
            "[forge_on_neoforge_extension_override] getEntityLifespan called by the game: true",
            "[Plexus Mod Loader] PLEXUS-COMPAT-229 1 Forge mod file(s) are NOT loaded: NeoForge hosts the game",
            "1 override(s) of Forge extension methods that",
            "ForgeOnNeoForgeExtensionUnfit\$SwingItem.onEntitySwing overrides IForgeItem.onEntitySwing(",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.add("[forge_on_neoforge_extension_unfit] constructed")
    }
    // Forge on NeoForge, F-N6: @Mod.EventBusSubscriber classes, which Forge's own FMLModContainer registers from the scan
    // data the host gives it: on the mod bus, on the default bus (each listener on its event's bus), on the Forge bus,
    // and for the client only, which the game test server does not register.
    scenarios.gameTest(
        "forgeOnNeoForgeEventSubscriber",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-event-subscriber"),
    ) {
        description = "Forge on NeoForge (F-N6): with -Dplexus.forgeOnNeoForge=on, a Forge mod's @Mod.EventBusSubscriber classes get their events on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "[forge_on_neoforge_event_subscriber] constructed",
            "[forge_on_neoforge_event_subscriber] mod bus subscriber got FMLCommonSetupEvent",
            "[forge_on_neoforge_event_subscriber] default bus subscriber got FMLLoadCompleteEvent",
            "[forge_on_neoforge_event_subscriber] Forge bus subscriber got ServerStartingEvent",
            "[forge_on_neoforge_event_subscriber] default bus subscriber got ServerStartedEvent",
            "[forge_on_neoforge_event_subscriber] server only subscriber got ServerStartedEvent",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.addAll("PLEXUS-COMPAT-229", "[forge_on_neoforge_event_subscriber] client only subscriber")
    }
    // Forge on NeoForge: Forge mods' Mixin configurations (manifest MixinConfigs) on NeoForge's game. forge-mixin injects
    // into vanilla MinecraftServer methods and runs; forge-on-neoforge-patched-mixin injects into Entity.canUpdate(),
    // which only MinecraftForge's patches add, and the link check's Mixin check leaves it out before it runs.
    scenarios.gameTest(
        "forgeOnNeoForgeMixin",
        modJars(
            ":test-mods:neoforge-gametest-harness",
            ":test-mods:forge-mixin",
            ":test-mods:forge-on-neoforge-patched-mixin",
        ),
    ) {
        description = "Forge on NeoForge: with -Dplexus.forgeOnNeoForge=on, a Forge mod's mixins of vanilla methods apply on NeoForge's game, and a Forge mod whose mixin targets a method only MinecraftForge's patches add is left out (PLEXUS-COMPAT-229), on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "[Plexus Mod Loader] PLEXUS-COMPAT-229 1 Forge mod file(s) are NOT loaded: NeoForge hosts the game",
            "forge_on_neoforge_patched_mixin.mixins.json EntityMixin: @Inject method canUpdate is not in net.minecraft.world.entity.Entity",
            "[forge_mixin] tickServer @Inject ran; getServerModName() = ",
            "+forge_mixin",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.add("[forge_on_neoforge_patched_mixin] constructed")
    }
    // Forge on NeoForge (ADR-0051 26): a Forge mod's @ModifyConstant of a constant NeoForge's game loads applies (the
    // range of a sound without a fixed range doubles from 16 to 32), and a Forge mod whose @ModifyConstant names a
    // constant the method does not load is left out before it is constructed.
    scenarios.gameTest(
        "forgeOnNeoForgeModifyConstant",
        modJars(
            ":test-mods:neoforge-gametest-harness",
            ":test-mods:forge-on-neoforge-constant",
            ":test-mods:forge-on-neoforge-constant-unfit",
        ),
    ) {
        description = "Forge on NeoForge (ADR-0051 26): with -Dplexus.forgeOnNeoForge=on, a Forge mod's @ModifyConstant of a constant NeoForge's game loads applies, and a Forge mod whose @ModifyConstant names a constant the method lacks is left out (PLEXUS-COMPAT-229), on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "[Plexus Mod Loader] PLEXUS-COMPAT-229 1 Forge mod file(s) are NOT loaded: NeoForge hosts the game",
            "forge_on_neoforge_constant_unfit.mixins.json SoundEventMixin: @ModifyConstant constant 17.0 is not in net.minecraft.sounds.SoundEvent#getRange",
            "[forge_on_neoforge_constant] constructed",
            "[forge_on_neoforge_constant] range of a variable range sound at volume 1: 32.0",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.add("[forge_on_neoforge_constant_unfit] constructed")
    }
    // Forge on NeoForge: where a Forge mod runs, as Forge's FMLEnvironment.dist, FMLLoader.getDist() and
    // FMLLoader.getGamePath() answer it; the host sets them from NeoForge's side and game directory before FML starts, so
    // the mod's mixin of Bootstrap.bootStrap and its constructor read the same.
    scenarios.gameTest(
        "forgeOnNeoForgeEnvironment",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-environment"),
    ) {
        description = "Forge on NeoForge: with -Dplexus.forgeOnNeoForge=on, a Forge mod reads the dedicated server side from Forge's FMLEnvironment.dist and FMLLoader.getDist(), in a mixin of Bootstrap.bootStrap and in its constructor, and the game directory from FMLLoader.getGamePath(), and keeps its @OnlyIn(Dist.DEDICATED_SERVER) method under Forge's dist cleaner, on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "[forge_on_neoforge_environment] Bootstrap.bootStrap: FMLEnvironment.dist = DEDICATED_SERVER",
            "[forge_on_neoforge_environment] constructed: FMLEnvironment.dist = DEDICATED_SERVER, FMLLoader.getDist() = DEDICATED_SERVER, isDedicatedServer() = true",
            "[forge_on_neoforge_environment] FMLLoader.getGamePath() is FMLPaths.GAMEDIR: true",
            // ADR-0051 37, 45: Forge's dist cleaner is offered the mod's classes, selects as on Forge and keeps what is
            // marked for this side.
            "Forge's dist cleaner is offered the classes of the Forge mods",
            "[forge_on_neoforge_environment] @OnlyIn(DEDICATED_SERVER) method kept: true",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.add("PLEXUS-COMPAT-229")
    }
    // Forge on NeoForge: a Forge mod registers display tests (IExtensionPoint.DisplayTest) on its FMLJavaModLoadingContext,
    // which Forge's own FMLModContainer keeps, as most Forge mods do in their constructor.
    scenarios.gameTest(
        "forgeOnNeoForgeExtensionPoint",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-extension-point"),
    ) {
        description = "Forge on NeoForge: with -Dplexus.forgeOnNeoForge=on, a Forge mod registers display tests with FMLJavaModLoadingContext.registerExtensionPoint and registerDisplayTest in its constructor, on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "[forge_on_neoforge_extension_point] display tests registered",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.add("PLEXUS-COMPAT-229")
    }
    // Forge on NeoForge: two Forge mods read Forge's ModList, which the host fills with the Forge mods it runs (each sees
    // the other, whichever FML constructs first; NeoForge's mods are not in it), and Forge's ModLoadingContext, whose
    // active container the host sets while a Forge mod is constructed and gets a lifecycle event.
    scenarios.gameTest(
        "forgeOnNeoForgeModList",
        modJars(
            ":test-mods:neoforge-gametest-harness",
            ":test-mods:forge-on-neoforge-mod-list",
            ":test-mods:forge-on-neoforge-mod-list-peer",
        ),
    ) {
        description = "Forge on NeoForge: with -Dplexus.forgeOnNeoForge=on, two Forge mods read Forge's ModList (isLoaded, getModContainerById, size, mod files, scan data), its loading mod list and ModLoadingContext.get() in their constructors and common setup, on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "[forge_on_neoforge_mod_list] ModList.isLoaded(forge_on_neoforge_mod_list_peer) = true, ModList.isLoaded(neoforge_gametest_harness) = false, ModList.size() = 2",
            "[forge_on_neoforge_mod_list] ModList.getModContainerById(forge_on_neoforge_mod_list): forge_on_neoforge_mod_list 1.0.0 \"Forge on NeoForge Mod List\"",
            // ADR-0051 38: Forge's own records of the mod files, from Forge's parser and scan.
            // ADR-0051 M2
            "[forge_on_neoforge_mod_list] NeoForge's loading issues with the warning: [first value], properties: {example=value}",
            "Forge on NeoForge: Forge's loading mod list has Forge's records of 2 Forge mod file(s)",
            "[forge_on_neoforge_mod_list] ModList.getModFileById: own file forge-on-neoforge-mod-list",
            "same as LoadingModList's: true, peer's mods [forge_on_neoforge_mod_list_peer], forge: net.minecraftforge.fml.loading.moddiscovery.ModFileInfo",
            "[forge_on_neoforge_mod_list] own file has mods.toml: true, container's dependencies: [forge!, minecraft!]",
            "[forge_on_neoforge_mod_list] ModList.getAllScanData() in common setup: 4 file(s), this mod's @Mod found: true",
            // ADR-0051 75: the files Forge's own launch lists.
            "[forge_on_neoforge_mod_list] ModList.getModFileById(minecraft) = $minecraft, ModList.getModFileById(forge) has a version: true",
            "[forge_on_neoforge_mod_list] ModLoadingContext.get() in the constructor: active namespace forge_on_neoforge_mod_list, container forge_on_neoforge_mod_list",
            "[forge_on_neoforge_mod_list] ModLoadingContext.get() in common setup: active namespace forge_on_neoforge_mod_list",
            "[forge_on_neoforge_mod_list] ModList.getMods() in common setup: [forge_on_neoforge_mod_list, forge_on_neoforge_mod_list_peer]",
            "[forge_on_neoforge_mod_list_peer] ModList.isLoaded(forge_on_neoforge_mod_list) = true",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.add("PLEXUS-COMPAT-229")
    }
    // Forge on NeoForge (ADR-0051 39): on a server, Forge's IClientItemExtensions names client classes the server does not
    // have, so a call of it fails as it does on MinecraftForge's own server (forgeItemExtensions, 26.2).
    val itemExtensionsOnAServer =
        "[forge_on_neoforge_item_extensions] IClientItemExtensions.of(stone) on a server: NoClassDefFoundError net/minecraft/client/renderer/entity/state/LivingEntityRenderState"
    scenarios.gameTest(
        "forgeOnNeoForgeItemExtensions",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-item-extensions"),
    ) {
        description = "Forge on NeoForge: with -Dplexus.forgeOnNeoForge=on, a Forge mod asks Forge's IClientItemExtensions for stone's client extensions on the game test server of the selected Minecraft version, which fails as on MinecraftForge's server."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(itemExtensionsOnAServer, "All 1 required tests passed", worldsSavedLine)
        unexpectedOutput.add("PLEXUS-COMPAT-229")
    }
    if (minecraft == "26.2") {
        // The same mod on MinecraftForge itself, the reference for forgeOnNeoForgeItemExtensions (ADR-0051 39).
        scenarios.gameTest("forgeItemExtensions", modJars(":test-mods:forge-on-neoforge-item-extensions")) {
            classpath(forgeClassPath)
            description = "Runs MinecraftForge through Plexus Mod Loader on the game test server with a Forge mod that asks Forge's IClientItemExtensions for stone's client extensions on the server."
            systemProperty("plexus.forge", "always")
            expectedOutput.addAll(itemExtensionsOnAServer, worldsSavedLine)
        }
    }
    // Forge on NeoForge (ADR-0051 41): Forge's ForgeVersion and MCPVersion read the versions of their packages in Forge's
    // universal jar's manifest, under NeoForge as on MinecraftForge's own server (forgeVersions, 26.2): both log "Forge
    // 65.1.5 (spec 65.1), Minecraft 26.2" there.
    val versionsOnAServer = "[forge_on_neoforge_versions] versions on a server: Forge "
    scenarios.gameTest(
        "forgeOnNeoForgeVersions",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-versions"),
    ) {
        description = "Forge on NeoForge: with -Dplexus.forgeOnNeoForge=on, a Forge mod reads the Forge and Minecraft versions from Forge's ForgeVersion and MCPVersion on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(versionsOnAServer, "), Minecraft $minecraft", "All 1 required tests passed", worldsSavedLine)
        unexpectedOutput.addAll("PLEXUS-COMPAT-229", "ExceptionInInitializerError")
    }
    if (minecraft == "26.2") {
        // The same mod on MinecraftForge itself, the reference for forgeOnNeoForgeVersions (ADR-0051 41).
        scenarios.gameTest("forgeVersions", modJars(":test-mods:forge-on-neoforge-versions")) {
            classpath(forgeClassPath)
            description = "Runs MinecraftForge through Plexus Mod Loader on the game test server with a Forge mod that reads the Forge and Minecraft versions from Forge's ForgeVersion and MCPVersion."
            systemProperty("plexus.forge", "always")
            expectedOutput.addAll(versionsOnAServer, "), Minecraft $minecraft", worldsSavedLine)
        }
    }
    // Forge on NeoForge (ADR-0051 42): on a server, Forge's GUI layers and client command handler behave as on
    // MinecraftForge's own server (forgeClientClasses, 26.2); the expected lines come from that run.
    val clientClassesOnAServer = listOf(
        "[forge_on_neoforge_client_classes] ForgeLayeredDraw on a server: made forge_on_neoforge_client_classes:probe",
        "[forge_on_neoforge_client_classes] ClientCommandHandler.getSource() on a server: fails (",
    )
    scenarios.gameTest(
        "forgeOnNeoForgeClientClasses",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-client-classes"),
    ) {
        description = "Forge on NeoForge: with -Dplexus.forgeOnNeoForge=on, a Forge mod makes a stack of Forge's GUI layers and asks Forge's client command handler for its source on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(clientClassesOnAServer)
        expectedOutput.addAll("All 1 required tests passed", worldsSavedLine)
        unexpectedOutput.add("PLEXUS-COMPAT-229")
    }
    if (minecraft == "26.2") {
        // The same mod on MinecraftForge itself, the reference for forgeOnNeoForgeClientClasses (ADR-0051 42).
        scenarios.gameTest("forgeClientClasses", modJars(":test-mods:forge-on-neoforge-client-classes")) {
            classpath(forgeClassPath)
            description = "Runs MinecraftForge through Plexus Mod Loader on the game test server with a Forge mod that makes a stack of Forge's GUI layers and asks Forge's client command handler for its source on the server."
            systemProperty("plexus.forge", "always")
            expectedOutput.addAll(clientClassesOnAServer)
            expectedOutput.add(worldsSavedLine)
        }
    }
    // Forge on NeoForge (ADR-0051 45): on a player's Forge the dist cleaner leaves a mod's classes alone, so a loaded mod
    // class keeps its member marked @OnlyIn for the other side, under NeoForge as on MinecraftForge (forgeOnlyIn, 26.2).
    val onlyInKept = "[forge_on_neoforge_only_in] on a server, a loaded class keeps its @OnlyIn(CLIENT) method: true"
    scenarios.gameTest(
        "forgeOnNeoForgeOnlyIn",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-only-in"),
    ) {
        description = "Forge on NeoForge: with -Dplexus.forgeOnNeoForge=on, a Forge mod loads a class with a method marked @OnlyIn(Dist.CLIENT) on the game test server of the selected Minecraft version, which keeps the method as on MinecraftForge."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(onlyInKept, "All 1 required tests passed", worldsSavedLine)
        unexpectedOutput.addAll("PLEXUS-COMPAT-229", "is annotated with @OnlyIn")
    }
    if (minecraft == "26.2") {
        // The same mod on MinecraftForge itself, the reference for forgeOnNeoForgeOnlyIn (ADR-0051 45).
        scenarios.gameTest("forgeOnlyIn", modJars(":test-mods:forge-on-neoforge-only-in")) {
            classpath(forgeClassPath)
            description = "Runs MinecraftForge through Plexus Mod Loader on the game test server with a Forge mod that loads a class with a method marked @OnlyIn(Dist.CLIENT)."
            systemProperty("plexus.forge", "always")
            expectedOutput.addAll(onlyInKept, worldsSavedLine)
        }
    }
    // Forge on NeoForge (ADR-0051 47): a Forge mixin into a class of one of the game's libraries (Brigadier's
    // CommandDispatcher), as No Chat Reports mixes into authlib. MinecraftForge's Mixin does not change the class and
    // the mod runs without it (forgeLibraryMixin, 26.2); under NeoForge the mod runs the same way, not left out.
    val libraryMixinRan = "[forge_on_neoforge_library_mixin] a Forge mixin into the library class CommandDispatcher ran"
    scenarios.gameTest(
        "forgeOnNeoForgeLibraryMixin",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-library-mixin"),
    ) {
        description = "Forge on NeoForge: with -Dplexus.forgeOnNeoForge=on, a Forge mod whose Mixin names a class of one of the game's libraries (Brigadier's CommandDispatcher) runs on the game test server of the selected Minecraft version, and the class is left as on MinecraftForge."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "NeoForge's FML runs 1 MinecraftForge mod file(s)", "All 1 required tests passed", worldsSavedLine)
        unexpectedOutput.addAll("PLEXUS-COMPAT-229", libraryMixinRan)
    }
    if (minecraft == "26.2") {
        // The same mod on MinecraftForge itself, the reference for forgeOnNeoForgeLibraryMixin.
        scenarios.gameTest("forgeLibraryMixin", modJars(":test-mods:forge-on-neoforge-library-mixin")) {
            classpath(forgeClassPath)
            description = "Runs MinecraftForge through Plexus Mod Loader on the game test server with a Forge mod whose Mixin names a class of one of the game's libraries (Brigadier's CommandDispatcher), which Forge's Mixin leaves as it is."
            systemProperty("plexus.forge", "always")
            expectedOutput.addAll("Forge mod loading, version ", worldsSavedLine)
            unexpectedOutput.add(libraryMixinRan)
        }
    }
    // Forge on NeoForge (ADR-0051 43): Forge's permission API answered by NeoForge's. Without a permission mod the
    // answers are the Forge nodes' defaults, as with MinecraftForge's default handler (forgePermission, 26.2); with a
    // NeoForge permission mod (neoforge-permission-handler) its handler gets the Forge nodes and decides for them.
    val permissionDefaults = "probe.allowed = true, probe.limit = 7, probe.limit in the nether = 3"
    val permissionNodes = "[forge_on_neoforge_permission] nodes registered: true"
    val permissionBridge = "Forge permission node(s) given to NeoForge's permission API, which answers Forge's (ADR-0051 43)"
    scenarios.gameTest(
        "forgeOnNeoForgePermission",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-permission"),
    ) {
        description = "Forge on NeoForge: with -Dplexus.forgeOnNeoForge=on, a Forge mod's permission nodes are NeoForge's too, and without a permission mod Forge's PermissionAPI gives their defaults on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            permissionBridge,
            permissionNodes,
            "[forge_on_neoforge_permission] $permissionDefaults",
            "[forge_on_neoforge_permission] permission handler: neoforge:default_handler",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.add("PLEXUS-COMPAT-229")
    }
    scenarios.gameTest(
        "forgeOnNeoForgePermissionHandler",
        modJars(
            ":test-mods:neoforge-gametest-harness",
            ":test-mods:forge-on-neoforge-permission",
            ":test-mods:neoforge-permission-handler",
        ),
    ) {
        description = "Forge on NeoForge: with -Dplexus.forgeOnNeoForge=on and a NeoForge permission mod, that mod's handler gets a Forge mod's permission nodes and Forge's PermissionAPI gives its answers on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            permissionBridge,
            "[neoforge_permission_handler] handler made for ",
            "has forge_on_neoforge_permission.probe.allowed: true",
            permissionNodes,
            "[forge_on_neoforge_permission] probe.allowed = false, probe.limit = 7, probe.limit in the nether = 3",
            "[forge_on_neoforge_permission] permission handler: neoforge_permission_handler:test",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.add("PLEXUS-COMPAT-229")
    }
    if (minecraft == "26.2") {
        // The reference for forgeOnNeoForgePermission (ADR-0051 43): on MinecraftForge itself Forge's own default
        // handler, made as Forge's initializePermissionAPI makes it, which Forge does not run on the game test server.
        scenarios.gameTest(
            "forgePermission",
            modJars(":test-mods:forge-on-neoforge-permission", ":test-mods:forge-permission-reference"),
        ) {
            classpath(forgeClassPath)
            description = "Runs MinecraftForge through Plexus Mod Loader on the game test server with a Forge mod that registers permission nodes and one that asks Forge's own default permission handler for them."
            systemProperty("plexus.forge", "always")
            expectedOutput.addAll(
                "[forge_on_neoforge_permission] Forge's permission API is not initialised on this server",
                "[forge_permission_reference] forge:default_handler gives $permissionDefaults",
                worldsSavedLine,
            )
        }
    }
    // Forge on NeoForge (ADR-0051 23): a data-only Forge mod (modLoader lowcodefml, no classes) is loaded by NeoForge's
    // FML with its default language loader, and its damage type is in the game's registry once the server has started.
    scenarios.gameTest(
        "forgeOnNeoForgeDataOnly",
        modJars(
            ":test-mods:neoforge-gametest-harness",
            ":test-mods:neoforge-data-probe",
            ":test-mods:forge-on-neoforge-data-only",
        ),
    ) {
        description = "Forge on NeoForge: with -Dplexus.forgeOnNeoForge=on, a data-only Forge mod (lowcodefml) is loaded by NeoForge's FML and its data pack registry entry is in the game, on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "is a data-only mod (modLoader lowcodefml); NeoForge's FML loads it with its own mod container",
            "[neoforge_data_probe] minecraft:damage_type forge_on_neoforge_data_only:plexus_probe: true",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.add("PLEXUS-COMPAT-229")
    }
    // Forge on NeoForge (ADR-0051 30): a Forge mod that nests a plain library with Forge's jar-in-jar; NeoForge's FML
    // loads the library from the mod's META-INF/jarjar/metadata.json, and the mod calls it when constructed.
    scenarios.gameTest(
        "forgeOnNeoForgeJarJar",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-jarjar"),
    ) {
        description = "Forge on NeoForge (ADR-0051 30): with -Dplexus.forgeOnNeoForge=on, a Forge mod nesting a plain library with Forge's jar-in-jar is constructed and calls the library, on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "[forge_on_neoforge_jarjar] constructed; the nested library says: hello from the nested library",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.add("PLEXUS-COMPAT-229")
    }
    // Forge on NeoForge (ADR-0051 60): a Forge mod that nests a Forge mod of its own, as Cherished Worlds nests
    // SpectreLib. MinecraftForge loads the nested jar as a mod (forgeNestedMod, 26.2); the runtime hands it over too, and
    // the nested mod reads Forge's default config folder and builds a channel with each side's version test.
    val nestedModLines = listOf(
        "[forge_on_neoforge_nested_child] constructed; default config folder: defaultconfigs; channel built: true",
        "[forge_on_neoforge_nested_mod] constructed; the nested mod is loaded: true",
    )
    scenarios.gameTest(
        "forgeOnNeoForgeNestedMod",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-nested-mod"),
    ) {
        description = "Forge on NeoForge (ADR-0051 60): with -Dplexus.forgeOnNeoForge=on, a Forge mod nesting a Forge mod with Forge's jar-in-jar runs with the nested mod constructed, on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(nestedModLines)
        expectedOutput.addAll("All 1 required tests passed", worldsSavedLine)
        unexpectedOutput.add("PLEXUS-COMPAT-229")
    }
    if (minecraft == "26.2") {
        scenarios.gameTest("forgeNestedMod", modJars(":test-mods:forge-on-neoforge-nested-mod")) {
            classpath(forgeClassPath)
            description = "Runs MinecraftForge through Plexus Mod Loader on the game test server with a Forge mod that nests a Forge mod (the reference for forgeOnNeoForgeNestedMod)."
            systemProperty("plexus.forge", "always")
            expectedOutput.addAll(nestedModLines)
            expectedOutput.add(worldsSavedLine)
        }
    }
    // Forge on NeoForge (ADR-0051 25): Forge's ItemTooltipEvent is passed on with the constructor shape of the release.
    // The server builds a stack's tooltip and the Forge listener's line is in it. On 26.1.2 (NeoForge 26.1.2.122 has no
    // getDisplay()) the shape takes the display from the stack (ADR-0051 55).
    scenarios.gameTest(
        "forgeOnNeoForgeTooltip",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-tooltip"),
    ) {
        description = "Forge on NeoForge (ADR-0051 25, 55): with -Dplexus.forgeOnNeoForge=on, a Forge mod's ItemTooltipEvent listener adds a line to the tooltip the server builds, on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "net.minecraftforge.event.entity.player.ItemTooltipEvent is passed on with its ",
            "[forge_on_neoforge_tooltip] constructed",
            "[forge_on_neoforge_tooltip] ItemTooltipEvent listener calls 1, line added to the tooltip true",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.add("PLEXUS-COMPAT-229")
    }
    // Forge on NeoForge (ADR-0051 62): Forge's TagsUpdatedEvent is passed on from NeoForge's client packet event in a
    // client game only, so a server calls no listener. Where NeoForge has one event with a cause instead (26.1, 26.1.1),
    // only the client packet's cause is passed on (ADR-0051 163).
    scenarios.gameTest(
        "forgeOnNeoForgeTagsUpdated",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-tags-updated"),
    ) {
        description = "Forge on NeoForge (ADR-0051 62): with -Dplexus.forgeOnNeoForge=on, a Forge mod with a TagsUpdatedEvent listener runs on the game test server of the selected Minecraft version, and the server's own tag update does not reach it."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "[forge_on_neoforge_tags_updated] constructed",
            "[forge_on_neoforge_tags_updated] TagsUpdatedEvent listener calls on the server 0",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.add("PLEXUS-COMPAT-229")
    }
    // Forge on NeoForge, F-N6: a Forge mod's COMMON and SERVER configs (Forge's ForgeConfigSpec), kept and loaded by
    // Forge's own config tracker: a value read in the constructor is its default (production), the COMMON file the mod
    // wrote with a value out of range is read and corrected before common setup, and the SERVER config loads from the
    // world's serverconfig folder when the server is about to start.
    scenarios.gameTest(
        "forgeOnNeoForgeConfig",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-config"),
    ) {
        description = "Forge on NeoForge (F-N6): with -Dplexus.forgeOnNeoForge=on, Forge's config tracker loads a Forge mod's COMMON config (correcting a value out of range) before common setup and its SERVER config from the world's serverconfig folder, on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "[forge_on_neoforge_config] count read in the constructor: 5",
            "Forge on NeoForge: Forge's config tracker loaded 1 COMMON config(s) of Forge mods (experimental, F-N6)",
            "[forge_on_neoforge_config] COMMON config loaded from forge_on_neoforge_config-common.toml: count 10, enabled false",
            "[forge_on_neoforge_config] common setup: COMMON config loaded before it true, count 10, corrected file holds count = 10 true",
            // ADR-0051 M5: a NeoForge config registered as through Forge Config API Port, heard of by Forge's event.
            "[forge_on_neoforge_config] NeoForge config loaded, by Forge's event: COMMON of forge_on_neoforge_config, size 7, in the event 7, file exists true",
            "[forge_on_neoforge_config] SERVER config loaded from forge_on_neoforge_config-server.toml: greeting hello",
            "Forge on NeoForge: Forge's config tracker loaded 1 SERVER config(s) of Forge mods from the world's serverconfig folder (experimental, F-N6)",
            "[forge_on_neoforge_config] server started: SERVER config in the world's serverconfig folder true, file exists true",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.addAll("PLEXUS-COMPAT-229", "no SERVER config loaded")
    }
    // Forge on NeoForge, F-N6 networking (ADR-0051 22): a Forge mod's play-phase SimpleChannel, registered as a NeoForge
    // payload type. On the game test server it sends to ALL with no players (Forge's PacketDistributor.getServer, redirected
    // to the game layer), then to a mock player through PLAYER and to its connection (Channel.toVanillaPacket and validate,
    // whose Connection.getProtocol() is redirected), and writes and reads one packet with the game's custom payload codec
    // (NeoForge's lookup, the host's codec). The client and server round trip runs in the forgeOnNeoForgeClient window.
    scenarios.gameTest(
        "forgeOnNeoForgeNetwork",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-network"),
    ) {
        description = "Forge on NeoForge (F-N6 networking): with -Dplexus.forgeOnNeoForge=on, a Forge mod's SimpleChannel is carried as a NeoForge payload type; sends to ALL, PLAYER and a connection, and a codec round trip, on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "[forge_on_neoforge_network] channel built: forge_on_neoforge_network:main",
            "Forge on NeoForge: 3 Forge channel(s) carried as NeoForge payloads ",
            "[forge_on_neoforge_network] sent to ALL with no players",
            "[forge_on_neoforge_network] mock player got 2 packet(s) on the channel",
            // ADR-0051 32: an event channel's send, and the remote check answered from NeoForge's negotiation.
            "[forge_on_neoforge_network] event channel: mock player got 1 packet(s), remote present true",
            "[forge_on_neoforge_network] codec round trip: id forge_on_neoforge_network:main, ",
            "read to the end true, written again the same true",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.addAll("PLEXUS-COMPAT-229", "NoSuchMethodError")
    }
    // Forge on NeoForge: a Forge mod's access transformer (META-INF/accesstransformer.cfg), which NeoForge's FML reads into
    // its own access transformer processor; the mod reads by reflection that the members it names are public. Its client
    // class line is not checked on the game test server, a dedicated server, where the class is absent.
    scenarios.gameTest(
        "forgeOnNeoForgeAccessTransformer",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-access-transformer"),
    ) {
        description = "Forge on NeoForge: with -Dplexus.forgeOnNeoForge=on, NeoForge's access transformer processor applies a Forge mod's access transformer to game classes, on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "[forge_on_neoforge_access_transformer] Bootstrap.isBootstrapped public: true, Bootstrap.wrapStreams public: true, DetectedVersion.createFromJson public: true",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.add("PLEXUS-COMPAT-229")
    }
    // The same mod with an access transformer line for a member only MinecraftForge's patches add (Entity.canUpdate()):
    // since ADR-0051 51 the line is skipped with one warning naming it, as both loaders' engines apply such a line to
    // nothing, and the mod runs with its other lines applied.
    scenarios.gameTest(
        "forgeOnNeoForgeAccessTransformerUnfit",
        modJars(":test-mods:neoforge-gametest-harness") + files(forgeAccessTransformerModUnfit),
    ) {
        description = "Forge on NeoForge: with -Dplexus.forgeOnNeoForge=on, a Forge mod whose access transformer names a member only MinecraftForge's patches add runs, with that line skipped and named in a warning (ADR-0051 51), on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "accesstransformer.cfg line 6 'public net.minecraft.world.entity.Entity canUpdate()Z': method canUpdate()Z is not in net.minecraft.world.entity.Entity; skipped",
            "[forge_on_neoforge_access_transformer] Bootstrap.isBootstrapped public: true, Bootstrap.wrapStreams public: true, DetectedVersion.createFromJson public: true",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.add("PLEXUS-COMPAT-229")
    }
    // Forge on NeoForge with a Fabric mod: NeoForge's mods share Fabric's Mixin (ADR-0026 30), which Forge mods'
    // Mixin configurations have not been run with, so forge-mixin is left out naming that.
    scenarios.gameTest(
        "forgeOnNeoForgeSharedMixin",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-mixin", fabric),
    ) {
        description = "Forge on NeoForge: with -Dplexus.forgeOnNeoForge=on and a Fabric mod in the game, a Forge mod with Mixin configurations is left out (PLEXUS-COMPAT-229) because NeoForge's Mixin is shared with Fabric's, on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        systemProperty("plexus.fabricApi", "off")
        expectedOutput.addAll(
            "[Plexus Mod Loader] PLEXUS-COMPAT-229 1 Forge mod file(s) are NOT loaded: NeoForge hosts the game",
            "MixinConfigs (with Fabric or Quilt mods, whose Mixin NeoForge's mods share)",
            "[fabric_hello] ",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.add("[forge_mixin] tickServer @Inject ran")
    }
    // Forge on NeoForge, link check: forge-on-neoforge-patch-member calls Entity.canUpdate(), which only MinecraftForge's
    // patches add, on the game's class and through its own Entity subclass. It is left out (229, naming both references)
    // before it runs, and the events mod next to it still runs with the game events.
    scenarios.gameTest(
        "forgeOnNeoForgeLinkCheck",
        modJars(
            ":test-mods:neoforge-gametest-harness",
            ":test-mods:forge-on-neoforge-events",
            ":test-mods:forge-on-neoforge-patch-member",
        ),
    ) {
        description = "Forge on NeoForge: with -Dplexus.forgeOnNeoForge=on, a Forge mod that calls a member only MinecraftForge's patches add is left out by the link check (PLEXUS-COMPAT-229) while another Forge mod runs, on the game test server of the selected Minecraft version."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "[Plexus Mod Loader] PLEXUS-COMPAT-229 1 Forge mod file(s) are NOT loaded: NeoForge hosts the game",
            "NeoForge hosts the game, and this MinecraftForge mod is not loaded due to: 2 Minecraft method(s) or field(s) this game version does not have (added by MinecraftForge patches absent from NeoForge, or the mod was built for another Minecraft version): com.example.forgeonneoforgepatchmember.PatchMemberEntity#canUpdate()Z, net.minecraft.world.entity.Entity#canUpdate()Z",
            "Forge on NeoForge: 22 NeoForge game event(s) passed on to Forge mods (experimental, F-N3)",
            "[forge_on_neoforge_events] constructed",
            "[forge_on_neoforge_events] EntityJoinLevelEvent: tagged entity joined false, untagged entity joined true",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.add("[forge_on_neoforge_patch_member] constructed")
    }
    // The same mod with only a Forge mod that requires it: the link check leaves it out, the host leaves out the mod that
    // requires it (FML would refuse it and stop the game), and with no Forge mod left NeoForge starts without Forge's API
    // jars and passes no Forge events on.
    scenarios.gameTest(
        "forgeOnNeoForgeLinkCheckAlone",
        modJars(
            ":test-mods:neoforge-gametest-harness",
            ":test-mods:forge-on-neoforge-patch-member",
            ":test-mods:forge-on-neoforge-needs-patch-member",
        ),
    ) {
        description = "Forge on NeoForge: with -Dplexus.forgeOnNeoForge=on, a Forge mod that calls a member only MinecraftForge's patches add is left out by the link check (PLEXUS-COMPAT-229), the Forge mod that requires it is left out with it, and NeoForge runs the game without Forge's API jars."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "[Plexus Mod Loader] PLEXUS-COMPAT-229 2 Forge mod file(s) are NOT loaded: NeoForge hosts the game",
            "net.minecraft.world.entity.Entity#canUpdate()Z",
            "PLEXUS-COMPAT-229 Forge mod forge_on_neoforge_needs_patch_member (",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.addAll(
            "[forge_on_neoforge_patch_member] constructed",
            "[forge_on_neoforge_needs_patch_member] constructed",
            "NeoForge game event(s) passed on to Forge mods",
            "NeoForge's FML runs",
        )
    }
    // With an entity in the world: without Forge's jars, no rule may call Forge's classes when an entity is saved or
    // removed.
    scenarios.gameTest(
        "forgeOnNeoForgeLinkCheckAloneEntities",
        modJars(
            ":test-mods:neoforge-gametest-harness",
            ":test-mods:forge-on-neoforge-patch-member",
            ":test-mods:forge-on-neoforge-needs-patch-member",
            ":examples:native-showcase-mod",
        ),
    ) {
        description = "Forge on NeoForge: when the link check leaves every Forge mod out, entities are still saved and removed without Forge's classes."
        runsNeoForge()
        gameArgumentOverrides.set(
            listOf("--universe", "universe", "--tests", "native_showcase:entity_joined_world_fires"),
        )
        expectedOutput.addAll("PLEXUS-COMPAT-229 2 Forge mod file(s) are NOT loaded", "All 1 required tests passed")
        unexpectedOutput.add("NoClassDefFoundError")
    }
}

// NeoForge 21.1 and 20.4 on the dedicated server (ADR-0043): FML 4's own startup on Plexus Mod Loader's ModLauncher, the mod
// found by FML's discovery (NeoForge 21.1 checks the EULA before it constructs mods; neoForgeWorldTest shows the construction),
// then the server stops at the EULA check. Plexus Mod Loader does not accept the EULA.
if (neoForgeOnModLauncher) {
    scenarios.gameTest("neoForgeFml4ServerBoot", modJars(":test-mods:neoforge-fml4-hello")) {
        description = "Starts NeoForge 21.1 / 20.4 and a NeoForge mod through Plexus Mod Loader on the dedicated server, up to the EULA check."
        launchTarget = "dedicated_server"
        gameArgumentOverrides.set(listOf<String>())
        runsNeoForge()
        expectedOutput.set(listOf(
            "[Plexus Mod Loader] FML's game layer:",
            // FML 4 lists the mods in a table; FML 2 (NeoForge 20.4) names each mod file its discovery found.
            if (minecraft == "1.20.4") "Found mod file \"neoforge-fml4-hello-" else "NeoForge FML 4 Hello 1.0.0 (neoforge_fml4_hello)",
            "[Plexus Mod Loader] Phase GAME_LAUNCH: NeoForge ",
            "You need to agree to the EULA in order to run the server",
        ))
    }
}

// How the refusal of NeoForge without the Java agent names FML: FML 4 (NeoForge 21.1 / 20.4, ADR-0043) says so.
val fmlNeedsInvokeOpened = when {
    minecraft == "1.20.4" -> "NeoForge's FML 2 needs java.lang.invoke opened to it"
    neoForgeOnModLauncher -> "NeoForge's FML 4 needs java.lang.invoke opened to it"
    else -> "NeoForge's FML needs java.lang.invoke opened to it"
}

val matrix = listOfNotNull(
    // A NeoForge mod laid out as Sodium's NeoForge build (test-mods/neoforge-early-service): the jar players install is
    // an FML library with an early service, and the mod is nested in it. FML loads the outer jar as an early service
    // and the mod from its JarJar, so the mod is constructed and mods that need it find it (corpusNeoForgeClient once
    // found Sodium missing for Iris, Sodium Extra and Reese's Sodium Options).
    // Not on FML 4 (NeoForge 21.1 / 20.4): the test mods are built for NeoForge 21.11 and later (they require neoforge
    // [21.11,)), and FML 4 has no graphics bootstrap plugins of this shape. Sodium's 1.21.1 build is an ordinary mod.
    if (neoForgeOnModLauncher) null else scenarios.gameTest(
        "neoForgeEarlyService",
        modJars(":test-mods:neoforge-early-service", ":test-mods:neoforge-gametest-harness") +
            (if (hasNeoForgeRelease && minecraftModules.startsWith("26.")) modJars(attributionProbe) else files()),
    ) {
        description = "Runs a NeoForge mod nested in an early service jar, as Sodium ships, through Plexus Mod Loader on the game test server."
        runsNeoForge()
        systemProperty("plexus.test.attributionProbe", "com.example.neoforgeearly.NeoForgeEarlyService")
        if (!hasNeoForgeRelease) {
            // No NeoForge release for this version (1.20.1): the mods are reported and left out, the game runs.
            expectedOutput.addAll(
                "PLEXUS-COMPAT-216 NeoForge cannot run here (java.io.IOException: Plexus Mod Loader has no NeoForge release for Minecraft $minecraft)",
                "NeoForge mod neoforge_early_service 1.0.0 (neoforge-early-service-$testModVersion.jar): BLOCKED - NOT loaded",
                "All 1 required tests passed",
            )
        } else {
            expectedOutput.addAll(
                "Found 1 early service jars",
                "[neoforge_early_service] Constructed by FML from the jar nested in the early service jar",
                "All 1 required tests passed",
            )
            if (minecraftModules.startsWith("26.")) {
                // FML defines the mod from its own copy of the nested jar (.cache/jij/); found by content (ADR-0055).
                expectedOutput.add(
                    "[attribution_probe] com.example.neoforgeearly.NeoForgeEarlyService: EXACT [neoforge_early_service] loader=neoforge file=neoforge-early-service-$testModVersion.jar!/META-INF/jarjar/",
                )
            }
            if (minecraftModules == "26.1" || minecraftModules == "26.2" || minecraftModules == "1.21.11") {
                // FML 10 (NeoForge 21.11, Minecraft 1.21.11, ADR-0038) and FML 11 run graphics bootstrap plugins before
                // they decide not to open the early window on a server.
                expectedOutput.addAll(
                    "Running graphics bootstrap plugin neoforge_early_service",
                    "[neoforge_early_service] early service ran before mod discovery",
                )
            } else {
                // FML 12 (NeoForge for 26.3) returns before running them when it is headless, as on this server.
                expectedOutput.add("Not loading early display in headless mode.")
                unexpectedOutput.add("Running graphics bootstrap plugin")
            }
        }
        unexpectedOutput.addAll("Attempted to select a dependency jar for JarJar which was passed in as source")
    },
    scenarios.gameTest("matrixNativeOnly", modJars(native)) { expectedOutput.add(nativeHello) },
    scenarios.gameTest("matrixFabricOnly", modJars(fabric)) { expectedOutput.add(fabricHello) },
    // NeoForge runs by default (ADR-0026), but needs Plexus Mod Loader's Java agent, which these scenarios start without:
    // the NeoForge mod is left out (216) and diagnosed as before.
    scenarios.gameTest("matrixNeoForgeOnly", modJars(neoforge)) {
        expectedOutput.addAll(
            "PLEXUS-COMPAT-216 NeoForge cannot run here (java.io.IOException: $fmlNeedsInvokeOpened",
            neoforgeBlocked,
        )
    },
    scenarios.gameTest("matrixNativeFabric", modJars(native, fabric)) { expectedOutput.addAll(nativeHello, fabricHello) },
    // NeoForge mods run together with Fabric mods (ADR-0026 30, neoForgeFabricGameTest), but this scenario starts
    // without Plexus Mod Loader's Java agent: the NeoForge mod is left out with the reason (216), the rest runs.
    scenarios.gameTest("matrixNativeFabricNeoForge", modJars(native, fabric, neoforge)) {
        expectedOutput.addAll(
            nativeHello,
            fabricHello,
            // NeoForge 21.1 / 20.4 run next to Fabric and Quilt mods too since 2.1.3 (ADR-0043 point 10).
            "PLEXUS-COMPAT-216 NeoForge cannot run here (java.io.IOException: $fmlNeedsInvokeOpened",
            neoforgeBlocked,
        )
    },
    // Mods of different loaders that need each other: all load, and each runs after what it needs.
    scenarios.gameTest(
        "dependencyCrossLoader",
        modJars(native, nativeLib, ":test-mods:native-addon", fabricLib, ":test-mods:fabric-addon"),
    ) {
        expectedOutput.addAll(
            "[Plexus Mod Loader] Fabric mod fabric_lib 1.2.0 (fabric-library-$testModVersion.jar): EXPERIMENTAL - loaded through the Fabric bridge",
            "[Plexus Mod Loader] Fabric mod fabric_addon 0.3.0 (fabric-addon-$testModVersion.jar): EXPERIMENTAL - loaded through the Fabric bridge",
            "[Plexus Mod Loader] Foreign mods: 2 loaded, 0 not loaded",
            "[Plexus Mod Loader] Loaded mod native_lib 2.1.0",
            "[Plexus Mod Loader] Loaded mod native_addon 1.0.0",
            "[fabric_addon] fabric_lib says hello-from-fabric-lib, native_lib says 42",
            // Plexus Mods initialise before the game starts, Fabric mods where Fabric Loader does (ADR-0020): the Plexus
            // Mod sees the Fabric library's classes, not yet its initialisation.
            "[native_addon] fabric_lib says not ready",
            // LifecycleEvents.MODS_INITIALIZED comes after the Fabric mods' initialisers (ADR-0022).
            "[native_addon] after every mod initialised, fabric_lib says hello-from-fabric-lib",
            "[Plexus Mod Loader] Loaded mods per loader: 3 Plexus, 2 Fabric, 0 Quilt, 0 Forge",
            // A Plexus Mod sees the Fabric mods in the same game (ModContext.mods()).
            "[native_lib] sees fabric_lib: fabric 1.2.0",
            "[native_lib] sees forge_hello: not loaded",
            nativeHello,
        )
    },
    // Mods that cannot run, including ones whose dependencies cannot run: each is reported and skipped, and
    // the game starts with the rest.
    scenarios.gameTest(
        "dependencyBlockedChains",
        modJars(
            native,
            fabricLib,
            neoforge,
            ":test-mods:fabric-wrong-version",
            ":test-mods:fabric-chain",
            ":test-mods:fabric-stale",
            ":test-mods:fabric-loader-user",
            ":test-mods:fabric-malformed",
            ":test-mods:fml-library",
        ) + files(corruptJar),
    ) {
        expectedOutput.addAll(
            nativeHello,
            "[fabric_lib] initialised",
            "[Plexus Mod Loader] Fabric mod fabric_old 1.0.0 (fabric-wrong-version-$testModVersion.jar): BLOCKED - NOT loaded",
            // A 1.21.x run builds fabric_old for ~1.20.4 instead (root build.gradle.kts), so it stays blocked there.
            "PLEXUS-COMPAT-114 [blocking] dependencies: requires Minecraft ${if (minecraft.startsWith("1.21")) "~1.20.4" else "~1.21.4"}, but $minecraft is running",
            "[Plexus Mod Loader] Fabric mod fabric_chain 1.0.0 (fabric-chain-$testModVersion.jar): BLOCKED - NOT loaded",
            "requires 'fabric_old' *, which is installed but not loaded: Fabric mod fabric_old 1.0.0",
            "requires 'blocked_example' *, which is installed but not loaded: NeoForge mod blocked_example 1.0.0",
            "requires 'fabric-api' *, which is not installed",
            "[Plexus Mod Loader] Fabric mod fabric_stale 1.0.0 (fabric-stale-$testModVersion.jar): BLOCKED - NOT loaded",
            "PLEXUS-COMPAT-112 [blocking] link check: 1 Minecraft class(es) this game version does not have (the mod was built for another version): net.minecraft.world.level.block.RemovedBlock",
            "PLEXUS-COMPAT-112 [blocking] link check: 1 Minecraft method(s) or field(s) this game version does not have (the mod was built for another version): net.minecraft.server.MinecraftServer#removedInThisVersion()I",
            "[Plexus Mod Loader] Fabric mod fabric_loader_user 1.0.0 (fabric-loader-user-$testModVersion.jar): BLOCKED - NOT loaded",
            "class(es) of the loader's runtime that Plexus Mod Loader does not provide: net.fabricmc.loader.impl.launch.knot.Knot",
            "[Plexus Mod Loader] Fabric mod fabric_malformed ? (fabric-malformed-$testModVersion.jar): BLOCKED - NOT loaded",
            "PLEXUS-COMPAT-205 fml-library-$testModVersion.jar is a NeoForge/Forge library (FMLModType GAMELIBRARY)",
            "PLEXUS-DISCOVERY-003 corrupt-download.jar cannot be read as a jar",
            "[Plexus Mod Loader] Foreign mods: 1 loaded, 6 not loaded",
        )
    },
    // Jar-in-jar: the bundle's nested mods (two levels deep) load as mods of their own, before the bundle;
    // the nested mod whose Mixin configuration needs a newer Mixin is blocked alone.
    scenarios.gameTest("nestedJars", modJars(native, ":test-mods:fabric-bundle")) {
        expectedOutput.addAll(
            nativeHello,
            "[Plexus Mod Loader] Fabric mod fabric_bundle 1.0.0 (fabric-bundle-$testModVersion.jar): EXPERIMENTAL - loaded through the Fabric bridge",
            "[Plexus Mod Loader] Fabric mod fabric_nested_lib 2.0.0 (fabric-nested-lib.jar): EXPERIMENTAL - loaded through the Fabric bridge",
            "PLEXUS-COMPAT-120 [limited] nested jar: inside fabric-bundle-$testModVersion.jar as META-INF/jars/fabric-nested-lib.jar",
            "[Plexus Mod Loader] Fabric mod fabric_nested_deep 3.0.0 (fabric-nested-deep.jar): EXPERIMENTAL - loaded through the Fabric bridge",
            "PLEXUS-COMPAT-120 [limited] nested jar: inside fabric-nested-lib.jar as META-INF/jars/fabric-nested-deep.jar",
            "[Plexus Mod Loader] Fabric mod fabric_nested_mixin 1.0.0 (fabric-nested-mixin.jar): BLOCKED - NOT loaded",
            "PLEXUS-COMPAT-124 [limited] nested jars: 1 of its 2 nested mods are not loaded, so it works only in part: fabric_nested_mixin [PLEXUS-COMPAT-132]",
            "[Plexus Mod Loader] Foreign mods: 3 loaded, 1 not loaded",
            "[fabric_nested_lib] initialised, deep library is two levels down",
            "[fabric_bundle] nested library is ready",
        )
    },
    // Fabric Loader's runtime API: FabricLoader.getInstance() answers from the mods Plexus Mod Loader loaded, and a
    // language adapter declared by one mod creates another mod's entrypoint.
    scenarios.gameTest(
        "fabricLoaderApi",
        modJars(
            native,
            nativeLib,
            fabricLib,
            ":test-mods:fabric-api-user",
            ":test-mods:fabric-adapter-provider",
            ":test-mods:fabric-adapter-user",
            ":test-mods:fabric-launcher-user",
        ),
    ) {
        expectedOutput.addAll(
            "[Plexus Mod Loader] Foreign mods: 5 loaded, 0 not loaded",
            "[fabric_api_user] environment SERVER, Minecraft $minecraft",
            "[fabric_api_user] Plexus Mod native_lib 2.1.0 is loaded: true",
            "[fabric_api_user] custom value answer = 42",
            "[fabric_api_user] 1 custom entrypoint(s): hello through a custom entrypoint",
            "[fabric_api_user] the main entrypoint FabricLoader returns is this instance: true",
            "[fabric_api_user] object share delivered fabric_api_user:answer = 42",
            "[fabric_api_user] config directory exists: true",
            "[fabric_adapter_user] created by the plexus_test language adapter",
            // Fabric Loader's internal launcher (FabricLauncherBase.getLauncher), as CustomSkinLoader uses it.
            "[fabric_launcher_user] extra-lib says hello-from-extra-lib (loaded by plexus-game), environment SERVER, development false",
            "[fabric_launcher_user] FabricLoaderImpl game provider: minecraft $minecraft",
        )
    },
    // Fabric class tweakers (ADR-0018): access lines become access widenings of the real game classes, which
    // the mod's entrypoint then uses; lines whose targets 26.2 lacks are left out with a warning, as Fabric Loader
    // applies them to nothing (ADR-0020).
    scenarios.gameTest(
        "fabricClassTweaker",
        modJars(native, ":test-mods:fabric-class-tweaker", ":test-mods:fabric-class-tweaker-stale"),
    ) {
        expectedOutput.addAll(
            nativeHello,
            "[Plexus Mod Loader] Fabric mod fabric_class_tweaker 1.0.0 (fabric-class-tweaker-$testModVersion.jar): EXPERIMENTAL - loaded through the Fabric bridge",
            "PLEXUS-COMPAT-129 [limited] class tweaker: fabric_class_tweaker.classtweaker (accessWidener, official): 3 line(s), 1 of them transitive, become 4 access widening(s)",
            "[Plexus Mod Loader] Fabric mod fabric_class_tweaker_stale 1.0.0 (fabric-class-tweaker-stale-$testModVersion.jar): EXPERIMENTAL - loaded through the Fabric bridge",
            "PLEXUS-COMPAT-137 [limited] link check: 2 access widening target(s) this game version does not have; not applied, as Fabric Loader applies such lines to nothing: class net/minecraft/world/level/block/RemovedBlock (fabric_class_tweaker_stale.classtweaker:3), field net/minecraft/util/Mth.REMOVED_TABLE:[F (fabric_class_tweaker_stale.classtweaker:2)",
            "[Plexus Mod Loader] Foreign mods: 2 loaded, 0 not loaded",
            // The stale field line still makes Mth accessible, as Fabric Loader's implied class access does.
            "[Plexus Mod Loader] Access widenings: 5 accepted, 0 rejected (5 from foreign mods' class tweakers)",
            "[fabric_class_tweaker] Mth.SIN has 65536 entries, private method answers true, SIN final: false",
        )
    },
    // Mixin (ADR-0020): a Fabric mod's mixins change real game classes (also ones Plexus Mod Loader transforms itself)
    // and its own classes, with an accessor, an invoker, a configuration plugin and MixinExtras; a mod whose Mixin
    // configurations Mixin would refuse is left out before start.
    scenarios.gameTest(
        "fabricMixin",
        modJars(native, ":test-mods:fabric-mixin", ":test-mods:fabric-mixin-broken"),
    ) {
        expectedOutput.addAll(
            nativeHello,
            "[Plexus Mod Loader] Fabric mod fabric_mixin 1.0.0 (fabric-mixin-$testModVersion.jar): EXPERIMENTAL - loaded through the Fabric bridge",
            "PLEXUS-COMPAT-131 [limited] mixins: 2 Mixin configuration(s), 1 for DEDICATED_SERVER (fabric_mixin.mixins.json)",
            "[Plexus Mod Loader] Fabric mod fabric_mixin_broken 1.0.0 (fabric-mixin-broken-$testModVersion.jar): BLOCKED - NOT loaded",
            // Mixin cannot read a configuration that is not in the jar, and Fabric Loader rethrows its error.
            "PLEXUS-COMPAT-132 [blocking] mixins: 2 Mixin configuration(s) Mixin would stop the game for: fabric_mixin_broken.missing.mixins.json is named in fabric.mod.json but not in the jar; fabric_mixin_broken.newer.mixins.json needs Mixin 0.9.0; Plexus Mod Loader has 0.8.7",
            "[Plexus Mod Loader] Foreign mods: 1 loaded, 1 not loaded",
            "[Plexus Mod Loader] Mixin: 1 configuration(s) from 1 Fabric mod(s) for DEDICATED_SERVER",
            "[fabric_mixin] config plugin loaded for com.example.compat.mixin.mixins",
            "[fabric_mixin] @Invoker and @Inject on OptionsAmbientOcclusionFix: mixin-was-here, true",
            "[fabric_mixin] @Accessor: Mth.SIN has 65536 entries",
            "[fabric_mixin] @ModifyArg on a mod class: sum = 32; MixinExtras @WrapOperation: product = 200",
            "[fabric_mixin] extend-enum: Difficulty.PLEXUS_MIXIN_TEST is an enum constant: true",
            "[fabric_mixin] mixinextras is loaded: true",
            "[fabric_mixin] tickServer @Inject ran; getServerModName() = plexus+fabric_mixin",
            "[fabric_mixin] getGameInstance() is this server: true",
            "PLEXUS-COMPAT-129 [limited] class tweaker: fabric_mixin.classtweaker (classTweaker, official): 0 line(s), 0 of them transitive, become 0 access widening(s) and 2 interface injection(s)",
            "[Plexus Mod Loader] Fabric bridge transforms classes with environment stripping, interface injection (2 line(s)), enum extension (1 line(s)), then Mixin 0.8.7 (FabricMC 0.17.4+mixin.0.8.7) with MixinExtras 0.5.5",
            "[Plexus Mod Loader] Initialising 1 foreign mod(s)",
            "[fabric_mixin] inject-interface: hello from an injected interface, tagged, generic com.example.compat.mixin.Injected${'$'}Tagged<java.lang.String>",
        )
    },
    // Quilt mods (ADR-0027): a mod with only quilt.mod.json runs on the Fabric bridge's Mixin, access widener and
    // entrypoint machinery and gets Quilt Loader's answers from Quilt Loader's API.
    // Its nested Fabric and Quilt mods load, the nested if_required mod nobody requires does not (307), Quilt's
    // pre_launch runs before Fabric's preLaunch and main, QSL's init does not run (303), Quilt language adapter
    // creates the entrypoint, and a world is saved.
    scenarios.gameTest(
        "quiltOnly",
        modJars(
            native,
            ":test-mods:quilt-hello",
            ":test-mods:quilt-adapter-provider",
            ":test-mods:quilt-adapter-user",
        ),
    ) {
        expectedOutput.addAll(quiltHelloLines)
        expectedOutput.addAll(
            nativeHello,
            "[quilt_hello] sees fabric_lib: not loaded (isModLoaded false)",
            "[quilt_adapter_user] created by the quilt_test language adapter",
            "[Plexus Mod Loader] Foreign mods: 6 loaded, 1 not loaded",
            "[Plexus Mod Loader] Loaded mods per loader: 1 Plexus, 2 Fabric, 4 Quilt, 0 Forge",
        )
        unexpectedOutput.addAll(quiltUnexpected)
        // No mod here needs a QSL module.
        unexpectedOutput.add("PLEXUS-COMPAT-308")
        expectedFiles.add("universe/gametestworld/level.dat")
    },
    // Quilt, Fabric and Plexus mods see each other: Quilt Loader's API answers for Fabric and Plexus mods, Fabric Loader's
    // and ModContext.mods() for the Quilt mod; fabric_lib 1.2.0 meets quilt_hello's optional "1.0.0" (Quilt reads it as
    // ^1.0.0) and does not break it (breaks is ALL of [fabric_lib, absent_b]); the jar with both metadata files runs as
    // a Fabric mod (310).
    scenarios.gameTest(
        "quiltFabricPlexus",
        modJars(native, nativeLib, fabricLib, ":test-mods:fabric-api-user", ":test-mods:quilt-hello", ":test-mods:fabric-quilt-dual"),
    ) {
        expectedOutput.addAll(quiltHelloLines)
        expectedOutput.addAll(
            nativeHello,
            "[quilt_hello] sees fabric_lib: NORMAL_FABRIC, group loader.fabric, version 1.2.0",
            "[quilt_hello] sees native_lib: OTHER, group loader.plexus, version 2.1.0",
            "[native_lib] sees quilt_hello: quilt 1.0.0",
            "[fabric_api_user] the main entrypoint FabricLoader returns is this instance: true",
            "[Plexus Mod Loader] Fabric mod fabric_quilt_dual 1.0.0 (fabric-quilt-dual-$testModVersion.jar): EXPERIMENTAL - loaded through the Fabric bridge",
            "PLEXUS-COMPAT-310 [limited] metadata: the jar has both fabric.mod.json and quilt.mod.json; it runs as a Fabric mod from fabric.mod.json",
            "[fabric_quilt_dual] Fabric entrypoint ran; this mod's type is fabric",
            "[fabric_quilt_dual] FabricLoader sees quilt_hello: quilt 1.0.0 Quilt Hello, authors [PlexusDev]",
            "[Plexus Mod Loader] Foreign mods: 7 loaded, 1 not loaded",
            "[Plexus Mod Loader] Loaded mods per loader: 2 Plexus, 5 Fabric, 2 Quilt, 0 Forge",
        )
        unexpectedOutput.addAll(quiltUnexpected)
        unexpectedOutput.add("PLEXUS-COMPAT-308")
        expectedFiles.add("universe/gametestworld/level.dat")
    },
    // Quilt mods that cannot run are reported with their reason and left out, and the game starts with the rest.
    scenarios.gameTest(
        "quiltBlocked",
        modJars(native, ":test-mods:quilt-qsl-resource", ":test-mods:quilt-blocked", ":test-mods:quilt-hello"),
    ) {
        expectedOutput.addAll(
            nativeHello,
            "[Plexus Mod Loader] Quilt mod quilt_qsl_resource 1.0.0 (quilt-qsl-resource-$testModVersion.jar): BLOCKED - NOT loaded",
            "PLEXUS-COMPAT-308 [limited] dependencies: depends on the QSL module 'quilt_resource_loader'; only QSL or Quilted Fabric API provide it",
            "PLEXUS-COMPAT-114 [blocking] dependencies: requires 'quilt_resource_loader' *, which is not installed",
            "[Plexus Mod Loader] Quilt mod quilt_plugin 1.0.0 (quilt-plugin-$testModVersion.jar): BLOCKED - NOT loaded",
            "PLEXUS-COMPAT-301 [blocking] loader plugin: declares a Quilt Loader plugin (experimental_quilt_loader_plugin)",
            "[Plexus Mod Loader] Quilt mod quilt_malformed 1.0.0 (quilt-malformed-$testModVersion.jar): BLOCKED - NOT loaded",
            "PLEXUS-COMPAT-300 [blocking] metadata: intermediate_mappings is absent (so org.quiltmc:hashed), which Quilt Loader does not support",
            "[Plexus Mod Loader] Quilt mod quilt_client_only 1.0.0 (quilt-client-only-$testModVersion.jar): BLOCKED - NOT loaded",
            "PLEXUS-COMPAT-305 [blocking] environment: minecraft.environment is client, process is DEDICATED_SERVER",
            "[Plexus Mod Loader] Quilt mod quilt_init_only 1.0.0 (quilt-init-only-$testModVersion.jar): EXPERIMENTAL - loaded through the Quilt bridge",
            "PLEXUS-COMPAT-311 [limited] QSL entrypoints [init com.example.compat.quiltblocked.InitOnly]: run as Fabric entrypoints",
            "[quilt_init_only] QSL init entrypoint ran",
            "[Plexus Mod Loader] Quilt mod quilt_hello 1.0.0 (quilt-hello-$testModVersion.jar): EXPERIMENTAL - loaded through the Quilt bridge",
            "[quilt_hello] entrypoint order: pre_launch -> preLaunch -> main",
            "[Plexus Mod Loader] Foreign mods: 5 loaded, 5 not loaded",
            "[Plexus Mod Loader] Loaded mods per loader: 1 Plexus, 2 Fabric, 3 Quilt, 0 Forge",
        )
        unexpectedOutput.addAll(quiltUnexpected)
        expectedFiles.add("universe/gametestworld/level.dat")
    },
    scenarios.gameTest("regressionTransformConflict", modJars(native, ":test-mods:transform-conflict")) {
        expectedOutput.addAll(
            "[Plexus Mod Loader] Rejected transformation: PLEXUS-TRANSFORM-004 rule=plexus:server_brand",
            "[Plexus Mod Loader] Rejected transformation: PLEXUS-TRANSFORM-004 rule=transform_conflict:server_brand",
            nativeHello,
        )
    },
)

// Native API: the showcase mod's own in-game tests, run on Mojang's game test server.
val nativeApiGameTests = scenarios.gameTest("nativeApiGameTests", modJars(":examples:native-showcase-mod")) {
    gameArgumentOverrides.set(listOf("--universe", "universe", "--tests", "native_showcase:*"))
    expectedOutput.set(
        listOf(
            "[Plexus Mod Loader] Native declarations: 8 block(s), 18 item(s), 3 entity type(s), 1 effect(s), 2 game rule(s), 1 sound(s), 1 command(s), 1 channel(s), 97 game test(s)",
            "[Plexus Mod Loader] Registered 8 block(s) and 18 item(s) from mods",
            "[Plexus Mod Loader] Registered 1 creative tab(s) from mods on 1 extra page(s)",
            "[Plexus Mod Loader] Transformed net/minecraft/commands/Commands with [plexus:commands]",
            "[Plexus Mod Loader] Added 1 feature(s) to",
            "[Plexus Mod Loader] Added 2 natural spawn(s) to",
            "[native_showcase] Loaded 2 showcase message(s)",
            "[native_showcase] Every mod is initialised",
            "All 97 required tests passed",
            "[native_showcase] Mod attributes verified on a cow and a player",
            "[native_showcase] Server starting (dedicated=false)",
            "[native_showcase] Tick lifecycle verified: 10 server ticks, alternating world ticks: true",
            "[native_showcase] Overworld loaded",
            "[native_showcase] Overworld saving",
            "[native_showcase] Overworld unloaded",
            "[native_showcase] Server stopped after",
        ),
    )
}

// Real mods from Modrinth, fixed by compat/mod-corpus-<version>.json (mod, version, SHA-512). The jars are
// downloaded into build/plexus/mod-corpus/<version>/<loader>/ and never committed.
val corpusRoot = layout.buildDirectory.dir("plexus/mod-corpus/$minecraft")
val modCorpus = tasks.register<dev.plexusmodloader.devtools.gradle.minecraft.ModCorpusTask>("modCorpus") {
    group = "verification"
    description = "Downloads the real-mod corpus listed in compat/mod-corpus-$minecraft.json (-PmodCorpusRefresh rebuilds the list from Modrinth)."
    lockFile = layout.projectDirectory.file("compat/mod-corpus-$minecraft.json")
    outputDirectory = corpusRoot
    gameVersion = minecraft
    if (minecraft.startsWith("1.")) {
        loaders = listOf("fabric")
    }
    refresh = providers.gradleProperty("modCorpusRefresh").map { it != "false" }.orElse(false)
    topPerLoader = providers.gradleProperty("modCorpusTop").map(String::toInt).orElse(40)
}
// Quilt full support Q5 (ADR-0027): every mod with a build for this version made for Quilt and not for Fabric, plus the
// mods those builds require, in compat/mod-corpus-quilt-<version>.json and build/plexus/mod-corpus/<version>/quilt/.
val modCorpusQuilt = tasks.register<dev.plexusmodloader.devtools.gradle.minecraft.ModCorpusTask>("modCorpusQuilt") {
    group = "verification"
    description = "Downloads the Quilt mod corpus listed in compat/mod-corpus-quilt-$minecraft.json (-PmodCorpusRefresh rebuilds the list from Modrinth)."
    lockFile = layout.projectDirectory.file("compat/mod-corpus-quilt-$minecraft.json")
    outputDirectory = corpusRoot
    gameVersion = minecraft
    loaders = listOf("quilt")
    refresh = providers.gradleProperty("modCorpusRefresh").map { it != "false" }.orElse(false)
    topPerLoader = 0
}
// ADR-0038: NeoForge and Forge run on some versions before 26.1, whose main corpus (mod-corpus-<version>.json) lists
// Fabric mods only. Their mods are listed in compat/mod-corpus-neoforge-<version>.json and mod-corpus-forge-<version>.json
// and downloaded into the same folders (build/plexus/mod-corpus/<version>/neoforge/ and forge/) the corpus runs read.
// Only for a version with a pinned release of the loader (neoforge-releases.properties, forge-releases.properties).
val hasForgeRelease = Properties().apply {
    rootProject.file("plexus-bridge-forge/src/main/resources/dev/plexusmodloader/compat/forge/forge-releases.properties")
        .inputStream().use(::load)
}.containsKey(minecraft)
fun registerLoaderCorpus(loader: String, present: Boolean): TaskProvider<dev.plexusmodloader.devtools.gradle.minecraft.ModCorpusTask>? =
    if (!minecraft.startsWith("1.") || !present) {
        null
    } else {
        tasks.register<dev.plexusmodloader.devtools.gradle.minecraft.ModCorpusTask>("modCorpus${loader.replaceFirstChar(Char::uppercase)}") {
            group = "verification"
            description = "Downloads the $loader mod corpus listed in compat/mod-corpus-$loader-$minecraft.json (-PmodCorpusRefresh rebuilds the list from Modrinth)."
            lockFile = layout.projectDirectory.file("compat/mod-corpus-$loader-$minecraft.json")
            outputDirectory = corpusRoot
            gameVersion = minecraft
            loaders = listOf(loader)
            refresh = providers.gradleProperty("modCorpusRefresh").map { it != "false" }.orElse(false)
            topPerLoader = providers.gradleProperty("modCorpusTop").map(String::toInt).orElse(40)
        }
    }
val modCorpusNeoForge = registerLoaderCorpus("neoforge", hasNeoForgeRelease)
val modCorpusForge = registerLoaderCorpus("forge", hasForgeRelease)
fun corpus(vararg loaders: String): FileCollection =
    files(loaders.map { loader -> corpusRoot.map { it.dir(loader).asFileTree.matching { include("*.jar") } } })

// Forge on NeoForge (ADR-0051, experimental): the corpus's Chunky, a MinecraftForge mod with Mixin configurations in its
// manifest, Forge's own event bus and Forge's paths, on NeoForge's game test server. The driver runs Chunky's commands
// once the server has started and keeps it running until Chunky's task is done, which needs Chunky's mixins.
if (minecraft.startsWith("26.")) {
    scenarios.gameTest(
        "forgeOnNeoForgeChunky",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:neoforge-chunky-driver") +
            files(corpusRoot.map { it.dir("forge").asFileTree.matching { include("Chunky-Forge-*.jar") } }),
    ) {
        description = "Forge on NeoForge: with -Dplexus.forgeOnNeoForge=on, the corpus's Chunky (a MinecraftForge mod with Mixin) runs on NeoForge's game test server and finishes a chunk generation task (network)."
        dependsOn(modCorpus)
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "Forge on NeoForge: NeoForge's FML runs 1 MinecraftForge mod file(s) with Forge's own mod container",
            "[neoforge_chunky_driver] chunky command registered: true",
            "Task finished for minecraft:overworld. Processed: ",
            "[neoforge_chunky_driver] chunky generation complete event for minecraft:overworld",
            "[neoforge_chunky_driver] chunky task done: true",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.addAll("PLEXUS-COMPAT-229", "chunky task done: false")
    }
    // ADR-0051 23: the corpus's Dungeons and Taverns, a data-only MinecraftForge mod (lowcodefml) of structures, is loaded
    // by NeoForge's FML with its default language loader; one of its structures is in the game's registry.
    scenarios.gameTest(
        "forgeOnNeoForgeDungeonsAndTaverns",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:neoforge-data-probe") +
            files(corpusRoot.map { it.dir("forge").asFileTree.matching { include("dungeons-and-taverns-*.jar") } }),
    ) {
        description = "Forge on NeoForge: with -Dplexus.forgeOnNeoForge=on, the corpus's Dungeons and Taverns (a data-only MinecraftForge mod) is loaded by NeoForge's FML and its structures are in the game (network)."
        dependsOn(modCorpus)
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "is a data-only mod (modLoader lowcodefml); NeoForge's FML loads it with its own mod container",
            "[neoforge_data_probe] minecraft:worldgen/structure nova_structures:badlands_miner_outpost: true",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.add("PLEXUS-COMPAT-229")
    }
    // F-N6: the corpus's No Chat Reports, a MinecraftForge mod with common, server and client Mixins, an access
    // transformer and a client listener of ClientPlayerNetworkEvent, passes the link check and the Mixin audit for the
    // server side and runs its common and server Mixins on NeoForge's game test server (its client side is not run here).
    scenarios.gameTest(
        "forgeOnNeoForgeNoChatReports",
        modJars(":test-mods:neoforge-gametest-harness") +
            files(corpusRoot.map { it.dir("forge").asFileTree.matching { include("NoChatReports-FORGE-*.jar") } }),
    ) {
        description = "Forge on NeoForge: with -Dplexus.forgeOnNeoForge=on, the corpus's No Chat Reports (a MinecraftForge mod with Mixins and an access transformer) runs on NeoForge's game test server (network)."
        dependsOn(modCorpus)
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "Forge on NeoForge: NeoForge's FML runs 1 MinecraftForge mod file(s) with Forge's own mod container",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.add("PLEXUS-COMPAT-229")
    }
}

// Mojang's game test server is neither a dedicated server nor a client. Left out of the game test runs, and run in
// corpusFabricServer instead:
// - Xaero's mods finish their server setup only for a DedicatedServer ("server instanceof DedicatedServer"), so their
//   own config registry stays unfrozen on the game test server and they stop it, under Fabric Loader too.
// - JourneyMap's Forge jar carries a Fabric stub whose preLaunch stops the game on purpose ("JourneyMap for Forge in
//   Fabric Loader"), which Plexus Mod Loader runs as Fabric Loader does.
val notOnGameTestServer = listOf("xaero*.jar", "journeymap-forge-*.jar")
// Mod builds that real Forge cannot run either, left out of every Forge run of the corpus (mods that require them are
// then left out with PLEXUS-COMPAT-209, as FML would refuse them):
// - GlitchCore 26.1.0.4 and TerraBlender 26.1.0.2 (the 26.1 corpus) declare no MixinConfigs in their manifests, the
//   only place Forge reads Mixin configurations from, so their Mixins never apply: GlitchCore's constructor throws its
//   platform stub's UnsupportedOperationException (PacketHandler.register), and TerraBlender's server start fails to
//   cast TheEndBiomeSource to its Mixin interface. Their later builds (GlitchCore 26.1.1.0.7, TerraBlender
//   26.1.2.0.3) name both configurations there. No other Forge jar of the 26.1 and 26.2 corpora has an undeclared
//   Forge Mixin configuration.
// - Cherished Worlds 16.0.1+26.1.2 (the 26.1 corpus) registers a listener class with a single @SubscribeEvent method
//   (ScreenEventsListener) in its client setup; Forge's EventBus (7.0.1 in Forge 62.0.9, 7.0.5 in 65.1.5) refuses
//   that with IllegalArgumentException "Only a single listener found", unconditionally (javap), so FML stops mod
//   loading on the client.
// - Better Advancements 0.6.0.76 (the 26.1.2 corpus) calls the package-private enum AdvancementTabType from its own
//   package and opens it only with a Fabric access widener (betteradvancements.accesswidener). Forge 64.1.5 reads no
//   access wideners (none of its libraries mention one), and neither its access transformer nor its binary patch makes
//   the class public (javap of the patched client jar), so its config load fails with IllegalAccessError on the client.
//   Vanilla 26.2 made the class public, so the 26.2 build runs.
// - Rhino 2101.2.7 (build 81 in the 26.1 corpus, build 85 in the 26.1.2 corpus) is a Minecraft 1.21 build that Modrinth
//   also lists for 26.1.x, with no pack.mcmeta. Forge's ResourcePackLoader.findPacks reads every mod file's root as a
//   pack and adds the warning fml.modloading.brokenresources when vanilla finds no metadata ("Missing metadata in pack
//   mod:rhino"), and ClientModLoader.completeModLoading shuts BusGroup.DEFAULT down on any loading warning before it
//   shows LoadingErrorScreen, whose buttons do not start it again (javap, Forge 64.1.5 and 65.1.5). Every game event,
//   ServerStartingEvent among them, then reaches no mod: Xaero's Minimap and World Map never create their server data
//   and disconnect the player on joining a world.
//   (2026-11-06, Minecraft 1.20.1) Sinytra Connector and Forgified Fabric API carry a second Fabric Loader (Connector's
//   language provider net.fabricmc.loader.impl.bootstrap.FabricLoaderHackyInjector, the loader nested in fabric-api).
//   FML 47 instantiates every language provider it finds and the provider stops with NoSuchFieldException launchPlugins;
//   they adapt Fabric mods to Forge, which Plexus Mod Loader's Fabric bridge does itself, so they are left out here.
//   ModernFix 5.27.91 (1.20.1) is not left out any more: it failed with MixinTargetAlreadyLoadedException for
//   ExtraCodecs$TagOrElementLocation ("loaded too early") because Plexus Mod Loader's game layer loaded Minecraft classes
//   before the launch plugins were initialized; PlexusModLauncher now initializes them at the end of the setup (ADR-0043).
val brokenUnderForge = listOf(
    "Connector-1.0.0-beta.49+1.20.1.jar",
    "fabric-api-0.92.6+1.11.15+1.20.1.jar",
    "GlitchCore-forge-26.1-26.1.0.4.jar",
    "TerraBlender-forge-26.1-26.1.0.2.jar",
    "cherishedworlds-forge-16.0.1+26.1.2.jar",
    "BetterAdvancements-Forge-26.1.2-0.6.0.76.jar",
    "rhino-2101.2.7-build.81.jar",
    "rhino-2101.2.7-build.85.jar",
)
// The corpus's Forge mods that are rightly left out beside NeoForge, by jar and with the reason. The runs of the
// corpus with Forge on NeoForge (server, client check and client window) fail when another one is left out, and when one
// of these runs, so that the list stays true.
val forgeModsLeftOutBesideNeoForge = buildMap {
    put("CrashAssistant-*.jar", "hooks into MinecraftForge's launcher internals, out of scope in 3.0.0")
    put("CustomSkinLoader_Universal-*.jar", "uses MinecraftForge's launcher internals, out of scope in 3.0.0")
    if (minecraft.startsWith("26.1")) {
        // Known limitations of 3.0.0 (CHANGELOG.md); both run on MinecraftForge.
        put("BHMenu-Forge-*.jar", "uses MinecraftForge's GUI widgets and GameShuttingDownEvent")
        put("ModernUI-Forge-*.jar", "uses Forge classes and Forge-patched members that NeoForge's game does not have")
    }
    if (minecraft == "26.1" || minecraft == "26.1.1") {
        // Forge 62 and 63 are these versions' releases; MinecraftForge leaves the same files out there.
        listOf(
            "AdvancementPlaques-*.jar", "Highlighter-*.jar", "Iceberg-*.jar", "InventoryProfilesNext-forge-*.jar",
            "Prism-*.jar", "carryon-forge-*.jar", "durabilitytooltip-*.jar", "libIPN-forge-*.jar",
            "supermartijn642configlib-*.jar",
        ).forEach { put(it, "requires Forge 64 or later, the release for 26.1.2") }
    }
    if (minecraft == "26.1") {
        val missingConfig = "its manifest names kuma_api.api.mixins.json, which no installed jar has; Forge 62.0.9 refuses it too"
        put("balm-forge-*.jar", missingConfig)
        put("kuma-api-forge-*.jar", "nested in Balm: $missingConfig")
    }
}
if (minecraft.startsWith("26.")) {
    // Forge on NeoForge, F-N8: every Forge mod of the corpus on NeoForge's
    // game test server with the flag on. The runtime's and the host's checks leave out what does not fit, each with
    // PLEXUS-COMPAT-229 and its reasons; the rest run. Left out as in the Forge runs: notOnGameTestServer and
    // brokenUnderForge. The log is the per-jar table of why a Forge mod does not run yet.
    val corpusForgeModsForServer = files(corpusRoot.map {
        it.dir("forge").asFileTree.matching {
            include("*.jar"); exclude(notOnGameTestServer); exclude(brokenUnderForge)
            // CWB (Cubes Without Borders) is a multi-loader jar; NeoForge runs its NeoForge entry, whose constructor
            // loads its config and reaches the client class com.mojang.blaze3d.platform.Window (NoClassDefFoundError on
            // the game test server: 5.0.0 on 26.3 and the 26.1.1 build, 2026-11-23), which stops mod construction. Not
            // a Forge mod; left out on every version.
            exclude("cwb-*.jar")
        }
    })
    // Client-only mods, which a server leaves out, by what their mods.toml says.
    val clientOnlyForgeMods = listOf(
        "BetterAdvancements-Forge-*.jar", "EuphoriaPatcher-*-forge.jar", "MouseTweaks-forge-*.jar",
        "ShoulderSurfing-Forge-*.jar", "bhmenu-forge-*.jar",
    ).associateWith { "a client-only mod" }
    scenarios.gameTest(
        "corpusForgeOnNeoForge",
        modJars(":test-mods:neoforge-gametest-harness") + corpusForgeModsForServer,
    ) {
        description = "Forge on NeoForge (F-N8): with -Dplexus.forgeOnNeoForge=on, every Forge mod of the corpus on NeoForge's game test server; those that do not fit are left out with PLEXUS-COMPAT-229 and their reasons (network)."
        dependsOn(modCorpus)
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        // ADR-0051 27: every reason of every Forge mod, one line each; the same mods run.
        systemProperty("plexus.forgeOnNeoForge.diagnose", "all")
        forgeModsThatRun.from(corpusForgeModsForServer)
        forgeModsLeftOut.set(forgeModsLeftOutBesideNeoForge + clientOnlyForgeMods)
        expectedOutput.addAll(
            "Forge on NeoForge: NeoForge's FML runs ",
            "Forge on NeoForge diagnosis: ",
            "All 1 required tests passed",
            worldsSavedLine,
        )
    }
}
// NeoForge mods that stop a real NeoForge server too (checked against NeoForge's own installed server, 2026-10-24),
// left out of the NeoForge server runs of the corpus; they run on the client:
// - Sodium's FML early service (SodiumWorkarounds) checks LWJGL, which a server does not have: FMLLoader.create stops in
//   ImmediateWindowHandler.load with NoClassDefFoundError org/lwjgl/Version before any mod loads. Sodium Extra, Reese's
//   Sodium Options and Iris (which do not declare Sodium as required) then stop the server when their Mixin plugins
//   reach Sodium's classes (NoClassDefFoundError .../sodium/client/services/PlatformRuntimeInformation).
// - ImmediatelyFast 1.16.5 (the 26.2 corpus) reads its configuration in its Mixin plugin with LWJGL's MathUtil when
//   Mixin selects its configurations (NoClassDefFoundError org/lwjgl/system/MathUtil), before the game starts. Its 26.1
//   build 1.15.3 does not, and runs on the server. Its 26.3 build 1.17.1 stops the same way under Plexus Mod Loader
//   (corpusNeoForge 26.3, 2026-10-27); a server has no LWJGL, so NeoForge's own server would too, but that was not run.
val notOnNeoForgeServer = listOf(
    "sodium-neoforge-*.jar",
    "sodium-extra-neoforge-*.jar",
    "reeses-sodium-options-neoforge-*.jar",
    "iris-neoforge-*.jar",
    "ImmediatelyFast-NeoForge-1.16.5+26.2.jar",
    "ImmediatelyFast-NeoForge-1.17.1+26.3.jar",
)
// NeoForge mods that construct client classes on a server: real NeoForge's server stops at mod construction (after the
// dedicated server's EULA check). Zoomify's bootstrap needs KeyMapping$Category (NoClassDefFoundError).
// NeoForge 20.4 (1.20.4 corpus, ADR-0043): Entity Texture Features and Entity Model Features declare no client side, and
// their Mixin into ResourceLocation (ETF) calls client classes at once (NoClassDefFoundError net/minecraft/client/gui/screens/Screen
// from ResourceLocation.isValidPath on the server).
val neoForgeClientClassesOnServer = listOf("zoomify-*.jar") +
    listOf("entity_texture_features_*.jar", "entity_model_features_*.jar").filter { minecraft == "1.20.4" }
// NeoForge mod builds that the pinned NeoForge release cannot run, although their neoforge.mods.toml accepts it
// (checked against NeoForge's own installed server, 2026-10-24): the 26.1 corpus has builds for later 26.1.x NeoForge
// releases. On NeoForge 26.1.0.19-beta, Architectury 20.0.4 and Veinminer 2.10.4 need NeoForge's BreakBlockEvent,
// which that release does not have (NoClassDefFoundError at mod construction), and Jade 26.1.12's Mixin shadows
// ReloadableServerResources.registryAccess, which Minecraft 26.1 does not have (InvalidMixinException). Real NeoForge
// stops mod loading for each; mods that require them are then left out with PLEXUS-COMPAT-217.
// Two more fail on the 26.1 client, found with corpusNeoForgeClientMixins and the first corpusNeoForgeClient run:
// - Iris 1.11.4+mc26.1.2's Sodium mixins (mixins.iris.compat.sodium.json) target Sodium 0.9 members that the 26.1
//   corpus's Sodium 0.8.9+mc26.1.1 does not have (@Shadow uniformBufferManager, renderOutOfGraph); a mixin of one mod
//   into another mod's class, so it fails the same under NeoForge's own launcher.
// - Zoomify 2.17.0+mc26.1.2 names a method argument in @Local(name = "partialTicks", argsOnly = true). Mixin reads
//   argument names from the local variable table only from behaviour version 0.17.0 (Locals.getInitialMethodLocals),
//   and FML 11.0.5 (NeoForge 26.1.0.19-beta) gives configurations without a behaviorVersion 0.16.5
//   (MixinFacade.DEFAULT_BEHAVIOUR_VERSION; 0.17.1 in FML 11.0.15 for 26.1.2), so its critical injection into
//   Camera.calculateFov fails and mod loading stops (sources of FML 11.0.5 and sponge-mixin 0.17.0).
// NeoForge 21.1 (ADR-0043): no mod of the 1.21.1 corpus is left out. ModernFix 5.27.27 once failed with
// MixinTargetAlreadyLoadedException ("loaded too early") until the launch plugins were initialized before Plexus Mod
// Loader's game layer loads Minecraft classes (ADR-0043 point 4); it is constructed now (corpusNeoForge, corpusNeoForgeServer).
// NeoForge 26.1.1.15-beta (the 26.1.1 corpus) fails the same three on a server (2026-11-07, corpusFabricNeoForge):
// BreakBlockEvent is missing for Architectury and Veinminer, and Jade's Mixin shadows the field that Minecraft 26.1.x
// does not have. Modrinth lists no newer Architectury build for NeoForge on Minecraft 26.1.1 than 20.0.4+neoforge (the
// only other, 20.0.2, is older), so the corpus cannot name one that fits. Iris and Zoomify fail on a client only; they
// are not checked on 26.1.1 (no window run) and stay in its corpus.
val brokenUnderNeoForge = listOf(
    "architectury-neoforge-20.0.4.jar",
    "veinminer-neoforge-2.10.4.jar",
    "Jade-mc26.1-NeoForge-26.1.12.jar",
).filter { minecraft == "26.1" || minecraft == "26.1.1" } + listOf(
    "iris-neoforge-1.11.4+mc26.1.2.jar",
    "zoomify-2.17.0+mc26.1.2-universal.jar",
).filter { minecraft == "26.1" } + listOf<String>(
).filter { minecraft == "1.21.1" } + listOf(
    // NeoForge 20.4 (ADR-0043): FML 2.0.17 reads META-INF/mods.toml only (no class of its loader names neoforge.mods.toml).
    // YACL 3.6.6 has both files; its mods.toml says loaderVersion = "" (its neoforge.mods.toml says "[1,)"), so FML stops
    // with "Missing language javafml version  wanted by yet_another_config_lib_v3..., found 2.0": the dedicated server
    // stops, the game test server goes on.
    "yet_another_config_lib_v3-3.6.6+1.20.4-neoforge.jar",
    // Jars made for NeoForge 20.4 whose mods.toml depends on neither "neoforge" nor "forge": nothing in the file says which
    // loader they are for, so they are Forge mods (ModFileScanner, ADR-0043), Forge runs, and the NeoForge mods beside them
    // are left out (PLEXUS-COMPAT-221). A rule that tells them apart is for the discovery's owner (loaderVersion "[2,)"
    // against Forge 49's "[49,)" would).
    "dynamic-fps-3.11.4+minecraft-1.20.2-neoforge.jar",
    "ImmediatelyFast-NeoForge-1.5.5+1.20.4.jar",
    "MouseTweaks-neoforge-mc1.20.4-2.26.jar",
).filter { minecraft == "1.20.4" }
// NeoForge mod builds that the pinned NeoForge release runs on a server but not on a client. Lambda Dynamic Lights
// 4.11.2+26.1.2 accepts Minecraft [26.1,26.1.2] and names no NeoForge version, so FML loads it on 26.1; its client
// initialisation (NeoForgePlatform$1.register, from LambDynLights.onInitializeClient through Yumi) needs NeoForge's
// TagsUpdatedEvent$ClientPacketReceived, which NeoForge 26.1.2.122's universal jar has and 26.1.0.19-beta's does not
// (NoClassDefFoundError in the fourth corpusNeoForgeClient run on 26.1, 2026-10-24; the same under NeoForge's own
// launcher, which loads the same jar with the same FML). The server never reaches that code (corpusNeoForge loads it).
// NeoForge 26.1.1.15-beta lacks the same class: two 26.1.1 client runs (2026-11-07) stopped in "Initializing game"
// with that NoClassDefFoundError, so 26.1.1 leaves it out too.
// FancyMenu 3.9.14 for NeoForge 26.3 stops every client on NeoForge 26.3.0.98 (corpusNeoForgeClient and
// corpusFabricNeoForgeClient, 2026-10-28): its injection into Minecraft.resizeGui reads Minecraft.getInstance().gui,
// and NeoForge's EarlyWindowHandoff.completeWindowHandoff calls Window.onFramebufferResize whenever the early loading
// screen is up (EarlyLoadingScreenController.current() non-null, the default), from Minecraft.<init> before it assigns
// gui (checked with javap -c on the patched client and the universal jar). Plexus Mod Loader's code is not on that
// path; the same launch under NeoForge's own launcher was not run. No newer 26.3 build on Modrinth (2026-10-28).
val brokenOnNeoForgeClient = when (minecraft) {
    "26.1", "26.1.1" -> listOf("lambdynamiclights-4.11.2+26.1.2.jar")
    "26.3" -> listOf("fancymenu_neoforge_3.9.14_MC_26.3.jar")
    else -> listOf()
} + listOf("zoomify-2.17.0+mc26.1.2-universal.jar").filter { minecraft == "26.1.1" }
// 26.1.1 (2026-11-07, corpusFabricNeoForgeClientBootstrap, after Lambda Dynamic Lights was left out): Zoomify stops the client at
// Bootstrap like on 26.1 (brokenUnderNeoForge above): FML 11.0.5 gives Mixin behaviour version 0.16.5, so Zoomify's
// @Local(name = "partialTicks", argsOnly = true) in Camera.calculateFov fails (SugarApplicationException, PLEXUS-COMPAT-133
// "could not transform net.minecraft.client.Camera"). A server never reaches it, so it stays in the other runs.
val lambDynamicLightsOnNeoForgeClient = brokenOnNeoForgeClient.none { it.startsWith("lambdynamiclights-") }
fun gameTestCorpus(vararg loaders: String): FileCollection =
    files(loaders.map { loader ->
        corpusRoot.map {
            it.dir(loader).asFileTree.matching { include("*.jar"); exclude(notOnGameTestServer); exclude(brokenUnderForge) }
        }
    })
// The corpus's NeoForge mods that a NeoForge game test server runs (corpusNeoForge).
fun neoForgeServerCorpus(): FileCollection =
    files(corpusRoot.map {
        it.dir("neoforge").asFileTree.matching {
            include("*.jar"); exclude(notOnNeoForgeServer); exclude(neoForgeClientClassesOnServer); exclude(brokenUnderNeoForge)
        }
    })
// The corpus's Fabric mods beside NeoForge on a server: as gameTestCorpus("fabric"), without the jars built for several
// loaders that NeoForge then runs and that a NeoForge server cannot (Zoomify's universal jar, as in corpusNeoForge).
fun fabricCorpusBesideNeoForgeServer(): FileCollection =
    files(corpusRoot.map {
        it.dir("fabric").asFileTree.matching {
            include("*.jar"); exclude(notOnGameTestServer); exclude(brokenUnderForge)
            exclude(notOnNeoForgeServer); exclude(neoForgeClientClassesOnServer); exclude(brokenUnderNeoForge)
        }
    })
// The counts below are those of the committed 26.2 corpus (nested mods included), reviewed mod by mod in
// docs/COMPATIBILITY.md; with -PmodCorpusRefresh they change. The 26.1 corpus's counts (on26_1) are reviewed the same
// way ("26.1 묶음 모드 수 검토"); 26.1.1 and 26.1.2 have their own corpora. Other versions' corpora are checked for a
// clean start, world save and server start, without fixed counts, until their counts are reviewed the same way.
val reviewedCorpus = minecraft == "26.2"
fun corpusCounts(reviewed: String, otherwise: String = "[Plexus Mod Loader] Foreign mods: ", on26_1: String? = null): String =
    when {
        reviewedCorpus -> reviewed
        minecraft == "26.1" && on26_1 != null -> on26_1
        else -> otherwise
    }
val corpusFabricMods = if (minecraft.startsWith("1.")) {
    gameTestCorpus("fabric")
} else {
    gameTestCorpus("fabric") + modJars(gameTestHarness)
}
val corpusScenarios = listOf(
    // Mojang's game test server: world creation, ticks and saving. Fabric API freezes registries only from
    // net.minecraft.server.Main, so the harness mod does the same on this start (see its source).
    scenarios.gameTest("corpusFabric", corpusFabricMods) {
        dependsOn(modCorpus)
        expectedOutput.addAll(
            corpusCounts("[Plexus Mod Loader] Foreign mods: 98 loaded, 73 not loaded", on26_1 = "[Plexus Mod Loader] Foreign mods: 91 loaded, 71 not loaded"),
            worldsSavedLine,
        )
        if (!minecraft.startsWith("1.")) {
            expectedOutput.add("[plexus_gametest_harness] froze registries after mod initialisation")
        }
    },
    // The real dedicated server start (net.minecraft.server.Main) with every Fabric mod: bootstrap, Mixin, mod
    // initialisation and Fabric API's registry freeze, up to the EULA check (Plexus Mod Loader never accepts it).
    scenarios.gameTest("corpusFabricServer", corpus("fabric")) {
        dependsOn(modCorpus)
        launchTarget.set("dedicated_server")
        gameArgumentOverrides.set(listOf<String>())
        expectedOutput.set(
            listOf(
                corpusCounts("[Plexus Mod Loader] Foreign mods: 100 loaded, 74 not loaded", on26_1 = "[Plexus Mod Loader] Foreign mods: 93 loaded, 72 not loaded"),
                corpusCounts("[Plexus Mod Loader] Initialising 100 foreign mod(s)", "[Plexus Mod Loader] Initialising ", "[Plexus Mod Loader] Initialising 93 foreign mod(s)"),
                "You need to agree to the EULA",
            ),
        )
    },
    // NeoForge itself runs the corpus's NeoForge mods on the game test server (ADR-0026, N6), with the harness that ticks
    // game tests, which NeoForge ticks only in development (neoForgeGameTest): FML constructs the mods, a world is
    // created, tested and saved. The same jars pass on NeoForge's own installed game test server with the same harness.
    scenarios.gameTest(
        "corpusNeoForge",
        files(corpusRoot.map {
            it.dir("neoforge").asFileTree.matching {
                include("*.jar"); exclude(notOnNeoForgeServer); exclude(neoForgeClientClassesOnServer); exclude(brokenUnderNeoForge)
            }
        }) + (if (neoForgeOnModLauncher) {
            modJars(":test-mods:neoforge-fml4-hello")
        } else {
            modJars(":test-mods:neoforge-gametest-harness", ":test-mods:neoforge-environment-probe")
        }),
    ) {
        dependsOn(modCorpus)
        modCorpusNeoForge?.let { dependsOn(it) }
        runsNeoForge()
        // NeoForge 21.1 and 20.4 (ADR-0043): no harness build; Plexus Mod Loader's own game test passes, and FML 4 constructs
        // the corpus's mods (modloading-worker lines) and the hello mod.
        if (neoForgeOnModLauncher) {
            expectedOutput.addAll(
                "[Plexus Mod Loader] NeoForge ",
                "[Plexus Mod Loader] FML's game layer:",
                "[neoforge_fml4_hello] constructed by FML",
                "All 1 required tests passed",
                worldsSavedLine,
            )
            expectedFiles.add("universe/gametestworld/level.dat")
        } else expectedOutput.addAll(
            // As under NeoForge, mods do not see Fabric Loader's or Quilt Loader's API (no Fabric or Quilt mods run), so
            // Yumi (in Lambda Dynamic Lights) runs on NeoForge and finds Lambda Dynamic Lights' default configuration;
            // when it saw Fabric Loader, the lookup came back empty and the client stopped (2026-10-24).
            "[neoforge_environment_probe] Fabric Loader API visible: false, Quilt Loader API visible: false",
            "for lambdynlights finds lambdynlights.toml: true",
            corpusCounts(
                "[Plexus Mod Loader] NeoForge 26.2.0.95 loads 38 NeoForge mod file(s) itself on Plexus Mod Loader's game class loader",
                "[Plexus Mod Loader] NeoForge ",
                "[Plexus Mod Loader] NeoForge 26.1.0.19-beta loads 35 NeoForge mod file(s) itself on Plexus Mod Loader's game class loader",
            ),
            // The same 56 modules NeoForge's own installation builds its game content class loader from, and the probe.
            corpusCounts("FML 11.0 loaded 50 mod(s); game layer of 57 module(s)", "[Plexus Mod Loader] FML ", "FML 11.0 loaded 40 mod(s); game layer of 46 module(s)"),
            "[Plexus Mod Loader] Phase GAME_LAUNCH: NeoForge ",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        expectedFiles.add("universe/gametestworld/level.dat")
    },
    // The real dedicated server start with the corpus's NeoForge mods (N8): Plexus Mod Loader's requirements check,
    // NeoForge's files, FML's discovery, early services, plugins, Mixin and game layer, and the game's start, up to the
    // EULA check. NeoForge checks the EULA before it constructs mods (as real NeoForge does; Plexus Mod Loader never
    // accepts it), so mod construction is checked on the game test server (corpusNeoForge).
    scenarios.gameTest(
        "corpusNeoForgeServer",
        files(corpusRoot.map {
            it.dir("neoforge").asFileTree.matching {
                include("*.jar"); exclude(notOnNeoForgeServer); exclude(neoForgeClientClassesOnServer); exclude(brokenUnderNeoForge)
            }
        }),
    ) {
        dependsOn(modCorpus)
        modCorpusNeoForge?.let { dependsOn(it) }
        runsNeoForge()
        launchTarget.set("dedicated_server")
        gameArgumentOverrides.set(listOf<String>())
        expectedOutput.set(
            listOf(
                // 2026-11-07: 37 -> 36 since this run leaves out neoForgeClientClassesOnServer too (Zoomify, ADR-0043 merge).
                corpusCounts(
                    "[Plexus Mod Loader] NeoForge 26.2.0.95 loads 36 NeoForge mod file(s) itself on Plexus Mod Loader's game class loader",
                    "[Plexus Mod Loader] NeoForge ",
                    "[Plexus Mod Loader] NeoForge 26.1.0.19-beta loads 33 NeoForge mod file(s) itself on Plexus Mod Loader's game class loader",
                ),
                if (neoForgeOnModLauncher) "[Plexus Mod Loader] FML's game layer:" else "[Plexus Mod Loader] FML ",
                "[Plexus Mod Loader] Phase GAME_LAUNCH: NeoForge ",
                "You need to agree to the EULA",
            ),
        )
    },
    // MinecraftForge runs the Forge mods and the jars built for several loaders (ADR-0021 G6) on the game test server:
    // FML constructs them, a world is created, ticks and is saved. (A dedicated server checks the EULA before Forge
    // loads mods, and Plexus Mod Loader never accepts it.)
    scenarios.gameTest("corpusForge", gameTestCorpus("forge")) {
        dependsOn(modCorpus)
        modCorpusForge?.let { dependsOn(it) }
        classpath(forgeClassPath)
        // The requirements check (PLEXUS-COMPAT-209), FML constructing the mods, and the world created, ticked and saved.
        expectedOutput.addAll(
            corpusCounts(
                "MinecraftForge 26.2-65.1.10: 32 of 38 Forge mod file(s) meet their requirements; 6 left out",
                "MinecraftForge $minecraft-",
                "MinecraftForge 26.1-62.0.9: 18 of 36 Forge mod file(s) meet their requirements; 18 left out",
            ),
            "Forge mod loading, version ",
            "All 1 required tests passed",
            worldsSavedLine,
        )
    },
    // The real dedicated server start with every Forge mod of the corpus (Forge full support B4): Plexus Mod Loader's
    // requirements check, Forge's files, FML's layers and transformation services, Mixin, and Forge's server launch
    // handler starting the game, up to the EULA check. A dedicated server checks the EULA before Forge constructs mods
    // (Plexus Mod Loader never accepts it), so mod construction is checked on the game test server (corpusForge).
    scenarios.gameTest(
        "corpusForgeServer",
        files(corpusRoot.map { it.dir("forge").asFileTree.matching { include("*.jar"); exclude(brokenUnderForge) } }),
    ) {
        dependsOn(modCorpus)
        modCorpusForge?.let { dependsOn(it) }
        classpath(forgeClassPath)
        launchTarget.set("dedicated_server")
        gameArgumentOverrides.set(listOf<String>())
        expectedOutput.set(
            listOf(
                "MinecraftForge $minecraft-",
                "[Plexus Mod Loader] Phase GAME_LAUNCH: MinecraftForge $minecraft-",
                "You need to agree to the EULA",
            ),
        )
    },
    // Fabric and Forge mods of the corpus in one instance (ADR-0021 G8): Fabric runs the Fabric mods, MinecraftForge
    // the Forge mods, and one Mixin serves both.
    scenarios.gameTest("corpusFabricForge", gameTestCorpus("fabric", "forge") + modJars(gameTestHarness, ":test-mods:fabric-host-patch-probe")) {
        dependsOn(modCorpus)
        modCorpusForge?.let { dependsOn(it) }
        classpath(forgeClassPath)
        expectedOutput.addAll(
            // The corpus mods, the harness and the probe below. Fabric mods whose mixins do not fit Forge's patch are
            // not loaded (ADR-0030), and with them the Fabric mods that need them.
            // 2026-10-27: no Fabric API module is left out next to Forge any more; Architectury, Balm and Lithium are.
            // Puzzles Lib runs since its item toss event follows Forge's ForgeHooks.onPlayerTossEvent (87 -> 88 loaded).
            // 2026-10-29: fabric-content-registries-v0 is left out (Forge moved drowning and fluid jumping into
            // FluidType hooks), and Puzzles Lib, which uses its classes, with it (88 -> 86 loaded).
            // 2026-10-29: the link check reads Forge's patched game first (ADR-0031), and fabric-biome-api-v1 writes
            // ChunkGenerator.featuresPerStep as a Supplier, which Forge made a ClearableLazy (86 -> 85 loaded).
            // 2026-11-01: Lithium runs: its CompoundTag$1 mixin applies to CompoundTag$2 (Forge adds an anonymous class
            // before vanilla's) and its Level.setBlock injection runs in Forge's markAndNotifyBlock (85 -> 86 loaded).
            // Balm's crop moisture wrap runs on Forge's isFertile, but Balm still needs fabric-biome-api-v1 (111).
            // 2026-11-01: fabric-biome-api-v1 and fabric-content-registries-v0 run as Plexus Mod Loader's builds on
            // Forge's hooks (ADR-0031), and Balm and Puzzles Lib, which need them, run too (86 -> 91 loaded; the copies
            // the host modules stand for count once).
            // 2026-11-01: fabric-rendering-fluids-v1 runs as Plexus Mod Loader's build too (Forge's fluid overlay check);
            // its two copies in the corpus count once (75 -> 74 not loaded).
            corpusCounts("[Plexus Mod Loader] Foreign mods: 91 loaded, 74 not loaded", on26_1 = "[Plexus Mod Loader] Foreign mods: 75 loaded, 81 not loaded"),
            // Without a pinned Forge release for this version (forge-releases.properties) Forge does not start; only Fabric runs.
            *(if (hasForgeRelease) arrayOf("share Fabric's Mixin", "Forge mod loading, version ") else arrayOf<String>()),
            "All 1 required tests passed",
            worldsSavedLine,
            // Fabric API's lifecycle events fire for a block entity replaced in its chunk. Forge 1.20.1's
            // LevelChunk.setBlockEntity scopes that local up to setRemoved() only; the injection moves before the call
            // (BEFORE_CALL, 212) instead of throwing InjectionError (test-mods/fabric-host-patch-probe, 2026-11-12).
            "[plexus_host_patch_probe] fabric-lifecycle-events-v1: replacing a block entity in its chunk unloads the replaced one: true",
            // Fabric API's own resource loader makes the Fabric mods' packs; Plexus Mod Loader adds none (ADR-0043).
            "[plexus_host_patch_probe] fabric-resource-loader-v0: the probe's own data file is in the server's resources: true",
        )
        if (!minecraft.startsWith("1.")) {
            // Before 26.1 (ADR-0038) no Fabric API host module stands in for the features below, and the Fabric mods that
            // Forge's patch rules out are not the 26.x ones, so these are checked on the 26.x versions only.
            expectedOutput.addAll(
                corpusCounts(
                    "PLEXUS-COMPAT-224 1 mod(s) are NOT loaded, because Plexus Mod Loader cannot run them as written on the game as MinecraftForge 26.2-65.1.10 patches it: architectury.",
                    "mod(s) are NOT loaded, because Plexus Mod Loader cannot run them as written on the game as MinecraftForge ",
                    // On 26.1 three Fabric API modules are left out with architectury; on 26.2 only architectury is.
                    "PLEXUS-COMPAT-224 4 mod(s) are NOT loaded, because Plexus Mod Loader cannot run them as written on the game as MinecraftForge 26.1-62.0.9 patches it: architectury, fabric-content-registries-v0, fabric-data-generation-api-v1, fabric-entity-events-v1.",
                ),
                // Fabric API features whose mixins meet members Forge's patch added or changed (test-mods/fabric-host-patch-probe).
                // Forge's own getConnection() serves Fabric's accessor; the rest of that accessor mixin applies (212).
                "[plexus_host_patch_probe] fabric-networking-api-v1: ServerCommonPacketListenerImpl implements ServerCommonPacketListenerImplAccessor: true; getConnection() is the listener's connection: true; getServer() is the listener's server: true",
                // Forge changed the field Fabric's attribute builder accessor reads to a Map: getBuilder() wraps it, through
                // the game class loader's own copy of AttributeBuilderBridge (linked to Forge's Guava).
                "[plexus_host_patch_probe] fabric-object-builder-api-v1: AttributeSupplier\$Builder implements AttributeSupplierBuilderAccessor: true; getBuilder() returns dev.plexusmodloader.compat.fabric.mixin.AttributeBuilderBridge\$ForwardingBuilder",
            )
        }
        if (minecraft == "26.3") {
            // Fabric API 26.3's TagBuilder.remove(TagEntry) and Forge 26.3's have the same code on their own lists: Forge's
            // stays, and Fabric's getRemovals() reads Forge's removeEntries, so both see the removal (212).
            expectedOutput.add(
                "[plexus_host_patch_probe] fabric-data-generation-api-v1: TagBuilder implements FabricTagBuilder: true; after removeElement(minecraft:apple), getRemovals() = [minecraft:apple] and the host's removal list = [minecraft:apple]",
            )
        }
        // Nothing runs half-applied: a mixin failure in the game would be one the check before the launch missed.
        unexpectedOutput.addAll("PLEXUS-COMPAT-225", "Critical injection failure", foreignModPacksLine)
    },
    // Fabric and NeoForge mods of the corpus in one instance (ADR-0026 30, 31): Fabric runs the Fabric mods, NeoForge's
    // FML the NeoForge mods and the jars built for both, and one Mixin (Fabric's) serves both, as Sinytra Connector
    // runs Fabric mods on NeoForge. Fabric mods register with NeoForge's registries open; Fabric mixins that meet
    // NeoForge's patches are moved to the patch (PLEXUS-COMPAT-226, 212) or keep the mod out (224, ADR-0030) as next to Forge.
    // NeoForge 21.1 and 20.4 (FML 4 and FML 2 on ModLauncher, ADR-0043 point 10): the same with the 1.x corpora. Their
    // Fabric mods freeze registries in their game layers (as corpusFabricMods), so no Fabric harness, and NeoForge's
    // side has the hello mod FML constructs (neoForgeWorldTest) in place of the 26.x harness and probe.
    scenarios.gameTest(
        "corpusFabricNeoForge",
        fabricCorpusBesideNeoForgeServer() + neoForgeServerCorpus() + (if (neoForgeOnModLauncher) {
            modJars(":test-mods:neoforge-fml4-hello", ":test-mods:fabric-host-patch-probe")
        } else {
            modJars(gameTestHarness, ":test-mods:neoforge-gametest-harness", ":test-mods:neoforge-environment-probe")
        }),
    ) {
        dependsOn(modCorpus)
        modCorpusNeoForge?.let { dependsOn(it) }
        runsNeoForge()
        expectedOutput.addAll(
            "Fabric or Quilt mod(s) run together; one Mixin serves both (ADR-0026 30)",
            "share Fabric's Mixin",
            "[Plexus Mod Loader] Phase GAME_LAUNCH: NeoForge ",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        if (neoForgeOnModLauncher) {
            expectedOutput.addAll(
                "for the Mixin Fabric mods share; FML's own Mixin does not start (ADR-0043)",
                "[neoforge_fml4_hello] constructed by FML",
                // The Fabric mods' assets and data are packs whichever Fabric API build serves them: next to NeoForge
                // 21.1 the corpus's Forgified Fabric API stands in for Fabric API's resource loader (139).
                "[plexus_host_patch_probe] fabric-resource-loader-v0: the probe's own data file is in the server's resources: true",
            )
            if (minecraft == "1.21.1") {
                expectedOutput.add("Fabric and Quilt mods not made by NeoForge 21.1.265's fabric-resource-loader-v0 (ADR-0043)")
            } else {
                unexpectedOutput.add(foreignModPacksLine)
            }
            // Nothing runs half-applied: a mixin failure in the game would be one the check before the launch missed.
            unexpectedOutput.add("PLEXUS-COMPAT-225")
        } else {
            expectedOutput.addAll(
                // With Fabric mods, Yumi in Lambda Dynamic Lights for NeoForge picks Fabric Loader's API and still finds
                // the mod's default configuration through Fabric's container for it (ADR-0026 36).
                "[neoforge_environment_probe] Fabric Loader API visible: true",
                "for lambdynlights finds lambdynlights.toml: true",
                // Cloth Config's Fabric build (cloth-config) and NeoForge build (cloth_config) are one mod under IDs each
                // loader spells its way: NeoForge's build runs, the Fabric build is left out, and Fabric mods that need it
                // use NeoForge's build. Both builds register Cloth's example config; with both, the client stopped
                // (ADR-0026 37, corpusFabricNeoForgeClient 2026-10-24).
                "PLEXUS-COMPAT-139 Fabric mod cloth-config (cloth-config-",
                "loads its own build of it as cloth_config (the same ID as NeoForge spells it)",
            )
        }
        unexpectedOutput.addAll("PLEXUS-COMPAT-216")
        expectedFiles.add("universe/gametestworld/level.dat")
    },
    // The join of corpusFabricNeoForge without a window (ADR-0026 40, 41): fabric-network-probe joins the game test
    // server as a client over a memory channel, through login and the configuration phase, where Fabric API's and
    // NeoForge's networking announce their channels (minecraft:register), negotiate and run their tasks, into the play
    // phase, where it sends its own Fabric API payload and echoes neoforge-network-probe's NeoForge payload, both
    // answered by the server, and gets a Fabric payload inside a bundle. Before ADR-0026 40, Fabric API's registration
    // payload met NeoForge's codec for minecraft:register and the server dropped the connection; before ADR-0026 41, a
    // play-phase payload Fabric API did not take reached Fabric API's configuration-phase handler ("Unknown addon"), and
    // NeoForge's bundle filter dropped Fabric's bundled payloads.
    scenarios.gameTest(
        "corpusFabricNeoForgeJoin",
        fabricCorpusBesideNeoForgeServer() + neoForgeServerCorpus() +
            modJars(
                gameTestHarness,
                ":test-mods:neoforge-gametest-harness",
                ":test-mods:fabric-network-probe",
                ":test-mods:neoforge-network-probe",
            ),
    ) {
        dependsOn(modCorpus)
        runsNeoForge()
        description = "A fake client joins the game test server with the corpus's Fabric and NeoForge mods, through login and configuration into the play phase, and exchanges Fabric's and NeoForge's play payloads."
        expectedOutput.addAll(
            "Fabric or Quilt mod(s) run together; one Mixin serves both (ADR-0026 30)",
            "[fabric_network_probe] reached the configuration phase: true",
            // Fabric API's registry sync does not fit NeoForge's patch and is not loaded (PLEXUS-COMPAT-224, ADR-0030), but
            // other Fabric API modules register fabric: channels (fabric:custom_ingredient_sync, fabric:recipe_sync/...;
            // measured true on 26.2 and 26.3, 2026-10-28).
            // 26.1 and 26.1.x: fabric-recipe-api-v1 was left out (224) because NeoForge 26.1 adds Ingredient.hashCode()
            // too; its method runs Fabric's code unless NeoForge's own custom ingredient is set, so it now serves both
            // (HostAddedMembers.guardedByAddedField, 212) and fabric:recipe_sync is registered there as well.
            "[fabric_network_probe] the server registered Fabric channels: true",
            "[fabric_network_probe] reached the play phase: true",
            "[fabric_network_probe] the server received Fabric echo \"hello\"",
            "[fabric_network_probe] the server answered Fabric's play payload: true",
            "[neoforge_network_probe] the server received echo \"hello\" from PlexusNetProbe",
            "[fabric_network_probe] the server answered NeoForge's play payload: true",
            "[fabric_network_probe] a Fabric payload in a bundle arrived: true",
            "[fabric_network_probe] the server kept the connection",
            // NeoForge's own channel registration (written with NeoForge's codec), its negotiation, and Fabric API's
            // common networking all went through.
            "minecraft:unregister (",
            "neoforge:network (ModdedNetworkPayload)",
            "c:register (CommonRegisterPayload)",
            // Fabric API's configuration-phase handler keeps to the configuration listener (ADR-0026 41).
            "PLEXUS-COMPAT-222 Fabric mod fabric-networking-api-v1 (fabric-networking-api-v1.mixins.json, ServerCommonPacketListenerImplMixin)",
            "All 1 required tests passed",
        )
        unexpectedOutput.addAll(
            "Failed to encode packet",
            "may not be sent to the client",
            "PLEXUS-COMPAT-216",
            "Unknown addon",
        )
    },
    // Sinytra Connector's own case: the corpus's Fabric mods on NeoForge, with no NeoForge build of any of them, so the
    // Fabric builds of Architectury, Balm, Lithium, Puzzles Lib and Forge Config API Port run against NeoForge's patch
    // (docs/PERFORMANCE.md measurement 9 found them failing under Connector). Only the harnesses are NeoForge mods.
    // NeoForge 21.1 and 20.4 (ADR-0043 point 10): the 1.21.1 NeoForge corpus has Forgified Fabric API, under whose ID
    // the Fabric corpus's Fabric API is left out (139) in corpusFabricNeoForge; here the Fabric builds run against
    // NeoForge's patch with the hello mod as the only NeoForge mod.
    scenarios.gameTest(
        "corpusFabricOnNeoForge",
        fabricCorpusBesideNeoForgeServer() + if (neoForgeOnModLauncher) {
            modJars(":test-mods:neoforge-fml4-hello")
        } else {
            modJars(gameTestHarness, ":test-mods:neoforge-gametest-harness")
        },
    ) {
        dependsOn(modCorpus)
        runsNeoForge()
        expectedOutput.addAll(
            "Fabric or Quilt mod(s) run together; one Mixin serves both (ADR-0026 30)",
            "[Plexus Mod Loader] Phase GAME_LAUNCH: NeoForge ",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        if (neoForgeOnModLauncher) {
            expectedOutput.add("[neoforge_fml4_hello] constructed by FML")
            unexpectedOutput.add("PLEXUS-COMPAT-225")
        }
        unexpectedOutput.addAll("PLEXUS-COMPAT-216", "PLEXUS-COMPAT-139")
        expectedFiles.add("universe/gametestworld/level.dat")
    },
    // The real dedicated server start with the corpus's Fabric and NeoForge mods, up to the EULA check: Plexus Mod Loader's
    // checks, NeoForge's files, FML's discovery and game layer, the shared Mixin and NeoForge's start of the game.
    // NeoForge's server checks the EULA before the game's bootstrap, so neither NeoForge's nor Fabric's mods initialise
    // before it (as corpusNeoForgeServer; Plexus Mod Loader never accepts the EULA).
    scenarios.gameTest(
        "corpusFabricNeoForgeServer",
        files(corpusRoot.map {
            it.dir("fabric").asFileTree.matching { include("*.jar"); exclude(notOnNeoForgeServer); exclude(brokenUnderNeoForge) }
        }) + files(corpusRoot.map {
            it.dir("neoforge").asFileTree.matching {
                include("*.jar"); exclude(notOnNeoForgeServer); exclude(neoForgeClientClassesOnServer); exclude(brokenUnderNeoForge)
            }
        }),
    ) {
        dependsOn(modCorpus)
        modCorpusNeoForge?.let { dependsOn(it) }
        runsNeoForge()
        launchTarget.set("dedicated_server")
        gameArgumentOverrides.set(listOf<String>())
        expectedOutput.set(
            listOf(
                "Fabric or Quilt mod(s) run together; one Mixin serves both (ADR-0026 30)",
                "[Plexus Mod Loader] FML ",
                "share Fabric's Mixin",
                "[Plexus Mod Loader] Phase GAME_LAUNCH: NeoForge ",
                "You need to agree to the EULA",
            ),
        )
        unexpectedOutput.addAll("PLEXUS-COMPAT-216")
    },
    scenarios.gameTest("corpusAll", gameTestCorpus("fabric", "neoforge", "forge") + modJars(native, fabric, gameTestHarness)) {
        dependsOn(modCorpus)
        // With Forge on NeoForge off, NeoForge does not run beside Forge mods (ADR-0026 34): its mods are named with the
        // reason, then diagnosed.
        systemProperty("plexus.forgeOnNeoForge", "off")
        expectedOutput.add("NeoForge mod file(s) are NOT loaded: MinecraftForge mods are in the same game")
        expectedOutput.addAll(nativeHello, fabricHello, corpusCounts("[Plexus Mod Loader] Foreign mods: 98 loaded, 160 not loaded", on26_1 = "[Plexus Mod Loader] Foreign mods: 92 loaded, 157 not loaded"), corpusCounts("[Plexus Mod Loader] Initialising 98 foreign mod(s)", "[Plexus Mod Loader] Initialising ", "[Plexus Mod Loader] Initialising 92 foreign mod(s)"), worldsSavedLine)
    },
)

// Diagnosis aid, not part of any check: NeoForge on the game test server with every jar of -PneoForgeProbeDir=<folder>
// and the harness that ticks game tests (-PmodProbeTarget=dedicated_server: the dedicated server up to the EULA check).
providers.gradleProperty("neoForgeProbeDir").orNull?.let { folder ->
    scenarios.gameTest("neoForgeProbe", files(fileTree(folder) { include("*.jar") }) + modJars(":test-mods:neoforge-gametest-harness")) {
        runsNeoForge()
        if (providers.gradleProperty("modProbeTarget").orNull == "dedicated_server") {
            launchTarget.set("dedicated_server")
            gameArgumentOverrides.set(listOf<String>())
            expectedOutput.set(listOf("You need to agree to the EULA"))
        } else {
            expectedOutput.addAll("All 1 required tests passed")
        }
    }
}

// The Quilt corpus (Quilt full support Q5, Q7, Q9; ADR-0027): every Quilt-only build of this Minecraft version and the
// mods they require (modCorpusQuilt). The same jars on Mojang's game test server (world creation, GameTest, saving), on
// the real dedicated server up to the EULA check, and together with the corpus's MinecraftForge mods.
// InvSearch Storage Indexer starts a web server (the JDK's HttpServer, whose dispatcher thread is not a daemon) when it
// initialises, so a dedicated server that stops at the EULA check never exits with it, under Quilt Loader too
// (quiltLoaderReference); it is left out of the dedicated server run only. The game test server stops the JVM itself.
val keepsTheServerJvmAlive = listOf("invsearch-storage-indexer-*.jar")
// Quilt corpus builds that real Quilt Loader cannot run on the client either, left out of the client runs:
// - NeoFullbright 1.0+mc26.2 (fabric.mod.json only): its ClientLanguageMixin has a non-static @ModifyArg handler on a
//   static target, which Mixin 0.8.7 refuses when ClientLanguage loads ("non-static callback method ... targets a
//   static method which is not supported", ModifyArgInjector.checkTarget), so the client stops while initialising.
//   Fabric Loader 0.19.5 and Quilt Loader 0.31.0-beta.4 apply mixins with the same Mixin
//   (net.fabricmc:sponge-mixin:0.17.4+mixin.0.8.7). Found by mixinAuditQuiltClient, its only failure in the 26.2,
//   26.1 and 26.1.2 Quilt corpora.
// - Icarus 4.2.0 (1.21.1) declares only quilted_fabric_api, but its init entrypoint uses QSL's networking, entity event
//   and lifecycle classes (ServerPlayConnectionEvents and others), which Quilted Fabric API 11.0.0-alpha.3 (QSL base only)
//   does not hold, so the client stops with NoClassDefFoundError when QSL runs init (corpusQuiltClient 2026-11-09).
// - LambdaBetterGrass 1.5.2+1.20.1 (1.20.1) holds both metadata files and runs as a Fabric mod (PLEXUS-COMPAT-310); its
//   Fabric-only MainMixin injects at the head of Main.*([Ljava/lang/String;Z)V, which 1.20.1's Main does not have (only
//   main([Ljava/lang/String;)V, in the obfuscated jar too), so Mixin stops the client, as it would under Fabric Loader.
//   Quilt Loader reads its quilt.mod.json, which does not name that configuration (corpusQuiltClient 2026-11-09).
// - Even Better Moon & Sun 1.1.0 (1.21.11, minecraft ~1.21.11) injects into DebugEntryPosition (method_72751) with
//   ChunkAccess (class_2791) parameters, but 1.21.11's method takes LevelChunk (class_2818), so Mixin refuses the
//   handler's descriptor, as under Fabric Loader (the same Mixin).
// - LAN Properties 1.0.0 (1.20.4) mixes into UUIDUtil, but Sparkweave's Mixin plugin (SparkweaveMixinConfigPlugin's
//   static initializer, through its QuiltPlatformService and StringRepresentable.fromEnum) loads ExtraCodecs and with it
//   UUIDUtil while Mixin selects the configurations, so Mixin refuses LAN Properties' configuration ("target ... was
//   loaded too early"), as under Quilt Loader with both mods (the same Mixin; JFR class load trace, 2026-11-09).
// - Utility Belt 2.0.1 (1.20.4) registers a key mapping from its common init entrypoint (Architectury's EnvExecutor),
//   which Quilted Fabric API 9.0.0-alpha.8 runs from Bootstrap.bootStrap (its registry sync BootstrapMixin.initialize
//   calls EntrypointUtil.invoke), before the client's Minecraft exists; Fabric API's key binding registry then reads
//   Minecraft.getInstance().options (NullPointerException), as under Quilt Loader with that build.
// - Create Empty Package 1.0.0 (1.20.1) shadows PackagerBlockEntity.notifyUpdate(), which the corpus's Create does not
//   have, so Mixin refuses the class; and Create: Dreams & Desires 0.1d (1.20.1) uses
//   com.simibubi.create.foundation.utility.Components, which it does not have either (NoClassDefFoundError in its main
//   entrypoint): mods built against other Create releases.
// - Keybind Profiles 1.2 (1.20.4) loads me.wawwior.config classes from its client_init entrypoint but neither nests nor
//   declares the library that has them (NoClassDefFoundError), as under Quilt Loader.
// - Lightning Podoboo 1.0.12 (1.20.4) nests Polymer 0.7.1, whose PolymerNetworking rebuilds
//   ClientboundCustomPayloadPacket.KNOWN_TYPES as an ImmutableMap while mods initialize; QSL networking's client_init
//   then puts its readers into that map (UnsupportedOperationException), as under Quilt Loader, which runs every init
//   entrypoint before client_init (Mixin export of the class, 2026-11-09: QSL's and Bad Packets' TAIL handlers apply).
// - Locki 0.11.1 standalone (1.20.1): DefaultInventoryNodes loads its Locki class, a QSL ModInitializer, but the jar
//   neither declares nor nests QSL, which the 1.20.1 corpus runs leave out (NoClassDefFoundError once a player's
//   inventory changes), as under Quilt Loader without QSL.
// - Kit Tunes 0.7.0 (any version) downloads its native library (Catculator) from the internet while the client's
//   MusicManager is made and stops the game when that fails ("Received invalid Content-Length header!", 1.20.4,
//   2026-11-09), so a window run would depend on that server.
// - Enchant Icon 1.1.1-13 (Quilt build in the 1.20.4 corpus) ships enchant_icon.accesswidener for the private
//   ItemOverrides.<init>() but its quilt.mod.json names no access_widener, so no loader applies it; its model override
//   then fails the first resource load (IllegalAccessError), the game reloads without resource packs and drops the
//   --quickPlaySingleplayer world, as under Quilt Loader.
// - MineLights 2.3.8.4 (any version) downloads MineLights.exe from the internet when the client starts, runs it as a
//   separate process on the test PC (a lighting server that shows its own tray notices, such as a blocked legacy
//   client) and searches the local network for lighting devices, so a window run would depend on that server and
//   start a program outside the game (corpusQuiltClient 1.20.4, 1.21.1, 2026-11-09).
// - Life Series 1.5.10 (1.21.11) opens its WorldWarningScreen when a world it has not opened before loads ("... has not
//   been opened before with the Life Series mod. Doing so will automatically change the world border, gamerules and
//   more. Do you want to proceed?") and waits for the player, so the client never reaches the world without someone at
//   the window; this was the stop of corpusQuiltClient 1.21.11 in 2.1.8 and 2.1.9 (passing only when a person clicked).
// - Advanced Graves 1.0.0 (1.21.11) adds the dimension snapgrave:dungeon from its data. Minecraft calls a world with a
//   dimension it does not know experimental (WorldDimensions.checkStability; Fabric API does not change that) and asks
//   for a backup when the world opens ("Worlds using Experimental Settings are not supported"), as under Quilt Loader.
// - Lucky Break 3.0.0 (1.21.11) adds its own pack mod/luckybreak/bridge/<n> to PackRepository (its PackRepositoryMixin)
//   without KnownPack information, so Minecraft calls the worldgen entries of its data experimental and asks for the same
//   backup when the world opens (Fabric API's own mod packs carry KnownPack information and do not).
val brokenOnQuiltClient = listOf(
    "NeoFullbright-1.0+mc26.2-quilt.jar",
    "kit-tunes-beaver-0.7.0.jar",
    "EnchantIcon-Quilt-1.20.1-1.1.1-13.jar",
    "minelights-2.3.8.4+1.20-quilt.jar",
    "minelights-2.3.8.4+1.20.5-quilt.jar",
    "minelights-2.3.8.4+1.21.11-quilt.jar",
    "minelights-2.3.8.4+26.1-quilt.jar",
    "minelights-2.3.8.4+26.2-quilt.jar",
    "minelights-2.3.8.4+26.3-quilt.jar",
) +
    listOf(
        "lan-properties_quilt-1.0.0+1.20.3-1.20.6.jar",
        "utility-belt-quilt-2.0.1+1.20.4.jar",
        "keybind_profiles-1.2+1.20.4.jar",
        "lightning-podoboo-1.0.12+minecraft-1.20.4.jar",
    ).filter { minecraft == "1.20.4" } +
    listOf("locki-0.11.1-standalone.jar").filter { minecraft == "1.20.1" } +
    listOf("create-empty-package-1.0.0-quilt-1.20.1.jar", "create_dd-0.1d.jar").filter { minecraft == "1.20.1" } +
    listOf("Icarus-Quilt-4.2.0.jar").filter { minecraft == "1.21.1" } +
    listOf("lambdabettergrass-1.5.2+1.20.1.jar").filter { minecraft == "1.20.1" } +
    listOf("even-better-moon-sun-1.1.0.jar", "lifeseries-1.5.10+1.21.11-fabric.jar", "Advanced_Graves-build.jar",
        "[Quilt]-luckybreak-3.0.0.jar").filter { minecraft == "1.21.11" }
// Quilt corpus data pack mods whose data the game cannot load, left out of the runs that load a world: PurpurPacks'
// 26.3 builds (pack.mcmeta max_format 107.1; 26.3's data format is 121) still hold 26.2-format enchantments and
// advancements, so 26.3's codecs stop the registry load ("No key type in MapLike[{"condition":"minecraft:match_tool"...",
// then recipe_unlocked advancements). Fabric API's resource loader and the game's codecs read them, as under Quilt
// Loader (corpusQuilt 26.3, 2026-10-27; with these five left out it passes).
val quiltDataBrokenOnGame = when (minecraft) {
    "26.3" -> listOf(
        "enchant_infinity_on_crossbow_v2.12-quilt.jar",
        "enchant_looting_on_shears_v1.13-quilt.jar",
        "enchant_elytra_ignores_unbreaking_v2.12-quilt.jar",
        "crafting_stonecutting_wood_doors_and_trapdoors_v1.12-quilt.jar",
        "crafting_stonecutting_wood_slabs_and_stairs_v1.13-quilt.jar",
    )
    // Terralith 2.4.10 for 1.20.4 (in both Quilt corpora): its structure set terralith:regular has the salt 235890235372,
    // which does not fit an int; read as -332965908 the game's codec refuses it (non-negative), so the world's
    // registries do not load (corpusQuilt 1.20.1 and 1.20.4, 2026-11-08).
    "1.20.1", "1.20.4" -> listOf("Terralith_1.20.4_v2.4.10.jar")
    else -> listOf()
}
val quiltBrokenUnderNeoForge = listOf("more-beets-1.0-release.jar").filter { minecraft == "26.1" } + listOf(
    // Modrinth's generated data pack wrappers (1.20.4 Quilt corpus): their neoforge.mods.toml names a javafml mod whose
    // class carries MinecraftForge's @Mod (net.minecraftforge.fml.common.Mod), which NeoForge 20.4's FML 2.0.17 does not
    // read, so FML's own ModLoader stops mod loading ("The following classes are missing, but are reported in the
    // mods.toml", corpusQuiltNeoForge 2026-11-08). The check is FML's, not Plexus Mod Loader's; NeoForge's own launcher
    // was not run with them.
    "infinite-items-1.1.jar", "items-timer-1.1.jar", "0,5-hp-1.1.jar",
).filter { minecraft == "1.20.4" } + listOf(
    // Constant Music 1.0.5 (1.21.1 Quilt corpus, a Fabric build): its main entrypoint (CommonClass.init) uses client
    // classes (fgr$n and others, left in their obfuscated names because the server's mappings do not have them), so any
    // server stops with NoClassDefFoundError once its fabric-screen-api-v1 dependency is there, as beside NeoForge
    // (corpusQuiltNeoForge 2026-11-08).
    "constantmusic-fabric-1.21-1.0.5.jar",
).filter { minecraft == "1.21.1" }
// The 1.21.1 NeoForge corpus has Forgified Fabric API, a NeoForge build of Fabric API (for Sinytra Connector). Beside it,
// Fabric API's own build is left out (139), its resource loader with it, and Forgified Fabric API's resource loader makes
// no packs for mods FML does not load; Plexus Mod Loader makes the Fabric and Quilt mods' packs itself (ForeignModPacks,
// ADR-0043). Before, their data was not read, and Quilt mods that place worldgen features through fabric-biome-api-v1
// stopped the game test server ("Missing key ... roadarchitect:road", "pearlanium_mod:end_pearled_ore", 2026-11-08), so
// corpusQuiltNeoForge left Forgified Fabric API out there; with it in, both run (2026-11-13).
// QSL runs before 26.1 since the remapped game jar keeps the obfuscated jar's frames (remapper revision 4, ADR-0048;
// modProbe with Quilted Fabric API alone and with Polymer on 1.20.1, 1.20.4 and 1.21.1, 2026-11-08). The 1.20.4 and
// 1.21.1 Quilt corpus runs keep QSL (quiltBrokenWithQsl lists the mods that stop a server with it). The 1.20.1 runs, and
// every run beside Forge or NeoForge, still leave out every jar that is or nests a QSL or Quilted Fabric API module, and
// the mods that need QSL are reported not loaded (114): with QSL, more than ten 1.20.1 corpus mods load client classes
// in their init entrypoints, and CristelLib 1.1.2's Mixin plugin loads PackResources while Mixin prepares the
// configurations, before QSL's resource loader Mixin gives it QuiltResourcePack, so QSL's own Pack hook stops with
// NoSuchMethodError (PackResources.getActivationType, 2026-11-09). Without QSL the folder is as a player without QSL
// installs it, with Fabric API, which the 1.21.1 Quilt corpus does not list (Quilted Fabric API stood for it), so those
// runs take the Fabric corpus's build.
fun isQslModuleId(id: String) =
    id == "qsl" || id.startsWith("quilted_fabric_") || (id.startsWith("quilt_") && id != "quilt_loader")
fun quiltModId(json: String): String? =
    Regex("\"quilt_loader\"\\s*:\\s*\\{.*?\"id\"\\s*:\\s*\"([^\"]+)\"", RegexOption.DOT_MATCHES_ALL)
        .find(json)?.groupValues?.get(1)
fun bringsQsl(jar: File): Boolean = try {
    ZipFile(jar).use { zip ->
        val own = zip.getEntry("quilt.mod.json")?.let { zip.getInputStream(it).use { input -> quiltModId(String(input.readAllBytes())) } }
        (own != null && isQslModuleId(own)) || zip.entries().asSequence().any { entry ->
            entry.name.startsWith("META-INF/jars/") && entry.name.endsWith(".jar") &&
                ZipInputStream(zip.getInputStream(entry)).use { nested ->
                    generateSequence { nested.nextEntry }.firstOrNull { it.name == "quilt.mod.json" }
                        ?.let { quiltModId(String(nested.readAllBytes())) }
                        ?.let(::isQslModuleId) == true
                }
        }
    }
} catch (e: IOException) {
    false
}
val qslInCorpus = minecraft in setOf("1.20.1", "1.20.4", "1.21.1")
fun leavesQslOut(besideHost: Boolean) = minecraft.startsWith("1.") && (besideHost || !qslInCorpus)
// Quilt corpus builds that stop every start, as they would under Quilt Loader (the same Mixin; Quilt Loader itself was
// not run on these versions):
// - OctoLib 0.5.0.1 (1.21.1) names octolib-common.mixin.json in quilt.mod.json, but its jar does not hold it; Mixin stops
//   while it reads the configurations (MixinInitialisationError).
// - Simple End Disable 1.0.0+1.19.2 (1.21.1) is built for 1.19.2: its required EndPortalBlockMixin redirects a call that
//   1.21.1's EndPortalBlock no longer makes, so Mixin refuses the class.
// - All-in-One Veinminer 1.1.1 (1.21.11) lists mta2.client.mixins.json for both sides; its GameMenuMixin class is
//   annotated @Environment(CLIENT), so on a server Mixin cannot load it and the required configuration stops the start.
// - Little Star 1.0.0 (1.20.1, 1.20.4) registers Fabric API's ClientTickEvents in its main entrypoint, a client class
//   that Fabric API's environment annotation keeps off a server.
// - Restful Hellscape 1.1.0+1.19.2 (1.21.1) injects into BedBlock.use with the hand parameter 1.20.5 removed.
// - Pride Land 1.1.3 (1.20.1, 1.20.4) registers boats through Terraform API, which it neither declares nor nests and
//   which the corpus does not hold (the link check's 113 lists com.terraformersmc.terraform.boat.api), so its
//   initialiser stops with NoClassDefFoundError.
// - OpenLink 1.1.1 for 1.21 (1.21.1) loads a client class in its main initialiser (fod, the obfuscated name the
//   server's mappings do not list), so a server stops with NoClassDefFoundError.
// - Tritium 1.3.2 (1.20.1, 1.21.1) loads its client config screen class in its main initialiser.
// - Graphene 1.5.0 (1.20.1) loads a client class (enn, which the server's mappings do not list) in its server tick
//   handler (MemoryCleaner.cleanupResources), so the game test server stops at the first tick.
// - LAN Properties 1.0.0 (1.20.4) is left out of every run, not only the client's (brokenOnQuiltClient, which says why):
//   once the link check let Sparkweave 0.204.0 load on servers too (2026-11-12), the game test server and the dedicated
//   server stopped the same way ("target ... was loaded too early", corpusQuilt and corpusQuiltServer 1.20.4).
val quiltBrokenOnGame = when (minecraft) {
    "1.20.1" -> listOf(
        "Little-Star-1.0.0-quilt.jar", "pride_land-1.1.3-1.20.1-quilt.jar", "tritium-quilt-1.20.1-1.3.2.jar",
        "Graphene-fabric-quilt-1.20.1-1.5.0.jar",
    )
    "1.20.4" -> listOf(
        "Little-Star-1.0.0-quilt.jar", "pride_land-1.1.3-1.20.4-quilt.jar", "lan-properties_quilt-1.0.0+1.20.3-1.20.6.jar",
    )
    "1.21.1" -> listOf(
        "OctoLib-QUILT-0.5.0.1.jar", "simple_end_disable-1.0.0+1.19.2.jar", "restful_hellscape-1.1.0+1.19.2.jar",
        "openlink-quilt-1.21-1.1.1.jar", "pride_land-1.1.3-1.21.1-quilt.jar", "tritium-quilt-1.21-1.3.2.jar",
    )
    "1.21.11" -> listOf("all-in-one-veinminer-quilt-1.1.1.jar")
    else -> listOf()
}
// owo-lib's MainMixin injects after the call Fabric Loader and Quilt Loader patch into net.minecraft.server.Main.main
// (Hooks.startServer, a required group of one); the Fabric bridge moves it to the version adapter's mod initialization
// call there (LoaderHookCalls), so MainMixin no longer stops the dedicated server (owo-lib was left out here until
// 2026-11-09). owo-lib 0.12.6 on 1.20.4 loads on the dedicated server since the link check notes Fabric API's client API
// (HudRenderCallback, TooltipComponentCallback, in Quilted Fabric API's client-only fabric-rendering-v1) there with 113
// instead of blocking with 111 (2026-11-12); 14 more mods loaded with it, Sparkweave 0.204.0 among them. The server then
// reaches the EULA check, where owo-lib 0.12.6's Eula mixin (overrideEulaAgreement) reads the console as 0.11.2's does
// on 1.20.1 (NoSuchElementException), so it is left out of this headless run as well; the game test server, which has
// no EULA check, loads it (corpusQuilt 1.20.4, 2026-11-12).
// XDLib 3.1.0 (1.21.1) replaces the EULA check with a prompt that reads the console ("Agree [Y/n]"); the server reaches
// it, but the run's expected EULA line never comes and the empty console stops it. owo-lib 0.11.2 (1.20.1) does the
// same (its Eula mixin asks "By answering 'true' ..." and its Scanner finds no console input, NoSuchElementException,
// corpusQuiltServer 1.20.1, 2026-11-09, after MainMixin had moved).
val quiltBrokenOnServer = when (minecraft) {
    // ArstArmorHud 0.2.0 (1.20.1) needs owo-lib's config classes in init, so it goes with owo-lib.
    "1.20.1" -> listOf("owo-lib-0.11.2+1.20.jar", "arstarmorhud-0.2.0+1.20.1.jar")
    "1.20.4" -> listOf("owo-lib-0.12.6+1.20.3.jar")
    "1.21.1" -> listOf("xdlib-3.1.0-neo+quilt.jar")
    else -> listOf()
}
// Quilt corpus mods that need QSL and stop a server with it, as they would under Quilt Loader with QSL installed (the
// same Mixin and QSL; Quilt Loader itself was not run), left out where the corpus runs keep QSL (1.20.4 and 1.21.1,
// 2026-11-09):
// - Regedit 1.0.2 is built for 1.20.2: its RegistryMixin shadows a MappedRegistry field (field_26683) that 1.20.1 and
//   1.20.4 do not have, so Mixin refuses the class.
// - OpenLink 1.1.1, its FRPC API and its ChmlFrp extension load client classes in their init entrypoints, or name an
//   init class their jar does not hold (openlink_frpc_api's ExampleModQuilt).
// - Quilt Crasher 2.0.0 stops the game on purpose.
// - Ghost State 0.1.0 registers QSL's @ClientOnly ClientEntityLoadEvents in its init entrypoint.
// - MC fetch 1.0.0 marks its init entrypoint's onInitialize @ClientOnly, so a server strips it (AbstractMethodError).
// - Constant Music 1.0.5 and LAN World Plug-n-Play (mcwifipnp) load client classes, in init and at server start.
// - Tools of Perseus 1.0.0+1.19.2 (minecraft >=1.19) has an @Accessor for ItemStack's tag field (field_8040), which
//   1.21.1's ItemStack does not have, so Mixin refuses ItemStack.
// - Items n Stuff 1.0 (1.21.1) loads a client class (fod) in its ModItems initialiser, from its main entrypoint.
// - No UI on Tab 1.1.0 (1.21.1) names a @ClientOnly class as its init entrypoint.
// - Simple Voice Chat 2.6.27 for 1.21.1 nests QSL's resource_loader 10.0.0-alpha.3, whose server LanguageMixin redirects
//   the ImmutableMap.Builder call in Language.loadDefault that Quilted Fabric API 11.0.0-alpha.3's own resource loader
//   (which does not use QSL's) redirects too; Mixin skips the second redirect and its required injection fails.
// - AntiCrash 1.0.0 and CrashMod 1.0.0 (1.21.1) name init entrypoints that their jars do not hold or that do not
//   implement QSL's ModInitializer.
// - Custom Player Models 0.6.27a for 1.21 (1.21.1) uses QSL's ServerLifecycleEvents in its init entrypoint without
//   declaring QSL's lifecycle_events module, which Quilted Fabric API 11.0.0-alpha.3 does not hold.
// - On 1.20.1 (2026-12-05; real Quilt Loader with Quilted Fabric API 7.7.0 stops the same way before the EULA check,
//   quiltLoaderReference -PquiltReferenceWith=qfapi-*.jar): Inventory Lock 1.0.0's init entrypoint loads QSL's
//   @ClientOnly ClientPlayNetworking, and its Inventory.swapPaint @Overwrite takes the constant that Ennui's Bigger
//   Inventories 0.1.0 modifies there, so with both Mixin stops when Inventory loads, on either loader (the same Mixin);
//   MCFT 1.0.4.6 names a class its jar does not hold (PlatformImpl), Mobs Are Friends 1.0.3 uses Cloth Config's
//   AutoConfig without declaring or nesting it, and ProxyFox Debug 1.0.0 needs the Kotlin standard library without
//   declaring it. Tools of Perseus starts there (1.20.1's ItemStack still has the field its accessor names).
//   Scrying Statues 1.0.0 uses GeckoLib without declaring or nesting it, so init stops with NoClassDefFoundError
//   (corpusQuiltServer 1.20.1, 2026-12-05; Quilt Loader refuses it earlier, for a missing icon). Engination 2.1.3 and
//   Moue's Milkshakes 1.4.1 stopped there the same way, on their nested LibGui 8.0.0 and Milk 1.2.60, which are not
//   loaded here; since then Plexus Mod Loader blocks them up front (146), so they stay in the runs. ConfigAPI-CJ 2.0.0 starts its config file watcher
//   (ConfigTracker$ConfigWatcher, not a daemon) in init: the dedicated server stays alive after the EULA check (thread
//   dump), and on the game test server the watcher throws NullPointerException (ConfigData.getConfigValues) once the
//   world saves.
//   A Plexus Mod Loader limit, not the mod's: with CristelLib 1.1.2, QSL's resource loader Mixin is not applied to
//   PackResources (no transformation is logged for it), so QSL's own Pack hook stops Bootstrap with NoSuchMethodError
//   (PackResources.getActivationType, from Language.loadDefault). CristelLib's Mixin plugin loads its platform class
//   while Mixin prepares the configurations, which loads PackResources before QSL's Mixin is ready. Real Quilt Loader
//   with Quilted Fabric API and CristelLib reaches the EULA check (quiltLoaderReference, 2026-12-05). ADR-0048.
val quiltBrokenWithQsl = listOf(
    "regedit-*.jar", "openlink*.jar", "quilt_crasher-*.jar", "ghost_state-*.jar", "mcfetch-*.jar",
    "constantmusic-quilt-*.jar", "mcwifipnp-*.jar", "itemsnstuff-*.jar", "nouiontab-*.jar",
    "voicechat-quilt-1.21.1-*.jar", "a-anticrash-quilt-*.jar", "crashmod-quilt-*.jar",
    "CustomPlayerModels-Quilt-1.21-*.jar",
) + listOf("tools_of_perseus-*.jar").filter { minecraft != "1.20.1" } + listOf(
    "inventorylock-1.0.0+1.20.1.jar", "mcft-quilt-1.0.4.6-backport.jar", "mods_are_friends-1.0.3.jar",
    "proxyfox-debug-1.0.0.jar", "scryingstatues-1.0.0+1.20.1.jar", "cristellib-1.1.2-quilt.jar", "ConfigAPI-CJ-quilt-mc-1.20-2.0.0.jar",
).filter { minecraft == "1.20.1" }
// Left out of the game test server runs only, where QSL is: QSL runs server_init entrypoints from its mixin into
// net.minecraft.server.Main (quilt_base server.MainMixin), and the game test server does not start through Main.
// Boring Default Game Rules 1.1.0 loads its configuration in server_init and checks it when GameRules is first made
// (MinecraftServer's static initializer), so the game test server stops there; the dedicated server runs it.
val qslServerInitOnly = listOf("boring_default_game_rules-*.jar").filter { qslInCorpus }
// Quilt corpus mods that load client classes on a server, left out of the game test server and the dedicated server
// runs (the client window run keeps them):
// - On 1.20.1, with QSL (2026-12-05; real Quilt Loader with Quilted Fabric API stops the same way, quiltLoaderReference
//   -PquiltReferenceWith=qfapi-*.jar): somft 0.7.0's NoteBlockMixin merges a handler that calls Minecraft.setScreen into
//   NoteBlock, so the server stops verifying NoteBlock from Blocks.<clinit> (NoClassDefFoundError for the client class
//   Screen); Build Box 1.0.3 loads LocalPlayer, Refulgence 0.1.1 RenderType, and Emi's Random Additions 1.0.1 QSL's
//   @ClientOnly ClientPlayNetworking in their init entrypoints. On the game test server, init also stops for Creator
//   Minecraft 1.0.0 and Backrooms 0.2.1 (Screen), ItemTransformHelper (fld) and VR Jester API 1.0.0 (enl), client classes
//   the server's mappings do not list, Eternis Plush 1.2.0 (Fabric API's client BlockRenderLayerMap; Quilt Loader stops
//   the same way), and TranslateOverlay 1.2.0, Registry Dumper 3000 1.1.0 and RPMTW Platform Mod 1.5.8 (client-only
//   classes, stripped on a server, 133: Architectury's ClientLifecycleEvent, RPMTW's @Environment(CLIENT) ConfigObject) (corpusQuilt 1.20.1, 2026-12-05).
// - Build Box 1.0.3+1.20.1 (1.20.4 corpus) loads a client class (fsj) from its init entrypoint (BuildBoxInit), so both
//   servers stop with NoClassDefFoundError (corpusQuilt and corpusQuiltServer 1.20.4, 2026-11-12, once the link check
//   no longer left it out for Fabric API's client API).
// - Better Parry 2.0 (1.21.1) loads a client class (fod) in its QSL init entrypoint, and Icarus 4.2.0 (1.21.1) uses
//   QSL's ServerPlayConnectionEvents (networking module) there, which Quilted Fabric API 11.0.0-alpha.3 does not hold,
//   as Custom Player Models does with lifecycle events. Both load on servers since the link check notes Fabric API's
//   client API there, and QSL's init entrypoints run on the 1.21.1 game test server since its start calls
//   BuiltInRegistries.bootStrap (corpusQuiltServer 1.21.1, 2026-11-12).
val quiltClientClassesOnServer = when (minecraft) {
    "1.20.1" -> listOf(
        "somft-0.7.0+1.20.1.jar", "build_box-1.0.3+1.20.1.jar", "emis_random_additions-1.0.1+1.20.1.jar",
        "refulgence-0.1.1+1.20.1.jar", "creatorminecraft-quilt-1.20.1-1.0.0-pre-alpha.jar", "eternis_plush-1.2.0+1.20.1.jar",
        "itemtransformhelper-quilt-1.20.jar", "VRJesterAPI-1.20.1-1.0.0-quilt.jar", "backrooms-0.2.1+1.20.1.jar",
        "TranslateOverlay-quilt-1.2.0-MC1.20.1.jar", "registry_dumper_3000-quilt-1.1.0.jar",
        "rpmtw-platform-mod-1.20-1.5.8-quilt.jar",
    )
    "1.20.4" -> listOf("build_box-1.0.3+1.20.1.jar")
    "1.21.1" -> listOf("betterparry-2.0+1.21.jar", "Icarus-Quilt-4.2.0.jar")
    else -> listOf()
}
val quiltFabricApiFromFabricCorpus = minecraft == "1.21.1"
fun quiltCorpus(gameTestServer: Boolean, besideHost: Boolean = false, client: Boolean = false): FileCollection =
    files(corpusRoot.map {
        it.dir("quilt").asFileTree.matching {
            include("*.jar")
            exclude(quiltBrokenOnGame)
            if (!client) {
                exclude(quiltClientClassesOnServer)
            }
            exclude(
                if (gameTestServer) {
                    notOnGameTestServer + quiltDataBrokenOnGame + qslServerInitOnly
                } else {
                    keepsTheServerJvmAlive + quiltBrokenOnServer
                },
            )
            if (leavesQslOut(besideHost)) {
                exclude { !it.isDirectory && bringsQsl(it.file) }
            } else if (qslInCorpus) {
                // Quilted Fabric API stands for Fabric API, as with Quilt Loader; both would be one ID twice (117).
                exclude("fabric-api-*.jar")
                exclude(quiltBrokenWithQsl)
            }
        }
    }) + files(corpusRoot.map {
        it.dir("fabric").asFileTree.matching {
            include(if (quiltFabricApiFromFabricCorpus && leavesQslOut(besideHost)) "fabric-api-*.jar" else "none")
        }
    })
// What no Quilt corpus run may show: a bridge that threw (002), and crashes.
val quiltCorpusUnexpected = listOf(
    "PLEXUS-COMPAT-002",
    "Exception in thread",
    "---- Minecraft Crash Report ----",
)
// Quilt mods of the corpus whose data the saved world must enable: a resource-only mod of each author family (its
// dependency on QSL's quilt_resource_loader is skipped "unless" Fabric API's resource loader is there), and two mods
// with classes and data.
val quiltDataPacks = when (minecraft) {
    "26.2" -> listOf(
        "beacon_base_amethyst", "crafting_re_dye_glass", "mr_magic_items", "stewbeet_lifestealfr",
        "vintage_animal_paintings_pack", "dwarfsandgiants", "gateway_of_doom",
    )
    "26.1" -> listOf(
        "beacon_base_amethyst", "crafting_re_dye_glass", "mr_magic_items", "stewbeet_lifestealfr",
        "stewbeet_more_apples", "dwarfsandgiants", "gateway_of_doom",
    )
    "26.1.2" -> listOf("mr_magic_items", "stewbeet_lifestealfr", "stewbeet_more_apples", "dwarfsandgiants", "gateway_of_doom")
    "26.3" -> listOf(
        "beacon_base_amethyst", "crafting_re_dye_glass", "mr_magic_items", "stewbeet_lifestealfr",
        "vintage_animal_paintings_pack", "dwarfsandgiants",
    )
    else -> listOf()
}
// Versions before 26.1 freeze registries in their game layers (as corpusFabricMods), so no harness there.
val quiltGameTestMods = if (minecraft.startsWith("1.")) quiltCorpus(true) else quiltCorpus(true) + modJars(gameTestHarness)
val quiltCorpusScenarios = listOf(
    scenarios.gameTest("corpusQuilt", quiltGameTestMods) {
        dependsOn(modCorpusQuilt)
        if (quiltFabricApiFromFabricCorpus) dependsOn(modCorpus)
        description = "The Quilt mod corpus on the game test server: world creation, GameTest, saving."
        // 26.2: 114 Quilt-only builds and 3 required mods, nested mods included; every mod left out is compared with
        // real Quilt Loader in docs/COMPATIBILITY.md ("Quilt 완전 지원 점검").
        expectedOutput.addAll(
            corpusCounts("[Plexus Mod Loader] Foreign mods: 135 loaded, 125 not loaded", on26_1 = "[Plexus Mod Loader] Foreign mods: 118 loaded, 115 not loaded"),
            corpusCounts("[Plexus Mod Loader] Loaded mods per loader: 0 Plexus, 55 Fabric, 80 Quilt, 0 Forge", "[Plexus Mod Loader] Loaded mods per loader: ", "[Plexus Mod Loader] Loaded mods per loader: 0 Plexus, 49 Fabric, 69 Quilt, 0 Forge"),
            corpusCounts("[Plexus Mod Loader] Mixin: 55 configuration(s) from 42 Fabric mod(s) and 12 Quilt mod(s) for DEDICATED_SERVER", "[Plexus Mod Loader] Mixin: ", "[Plexus Mod Loader] Mixin: 49 configuration(s) from 38 Fabric mod(s) and 10 Quilt mod(s) for DEDICATED_SERVER"),
            corpusCounts("[Plexus Mod Loader] Initialising 135 foreign mod(s)", "[Plexus Mod Loader] Initialising ", "[Plexus Mod Loader] Initialising 118 foreign mod(s)"),
            corpusCounts(
                "[voicechat] Voice chat server started at port",
                if (minecraft.startsWith("1.")) "[Plexus Mod Loader] Initialising " else "All 1 required tests passed",
            ),
            worldsSavedLine,
        )
        unexpectedOutput.addAll(quiltCorpusUnexpected)
        expectedFiles.add("universe/gametestworld/level.dat")
        // Most Quilt-only builds are data packs packed as mods. Fabric API's resource loader turns every loaded mod into
        // a pack, Quilt mods included, and the saved world lists them as enabled data packs.
        val world = runDirectory.file("universe/gametestworld/level.dat")
        doLast {
            val level = GZIPInputStream(world.get().asFile.inputStream()).use { it.readBytes() }
                .toString(Charsets.ISO_8859_1)
            val missing = quiltDataPacks.filter { "\u0000${it.length.toChar()}$it" !in level }
            if (missing.isNotEmpty()) {
                throw GradleException("corpusQuilt: the saved world does not enable the data packs of $missing")
            }
            println("corpusQuilt: the saved world enables the data packs of ${quiltDataPacks.size} Quilt mod(s)")
        }
    },
    scenarios.gameTest("corpusQuiltServer", quiltCorpus(false)) {
        dependsOn(modCorpusQuilt)
        if (quiltFabricApiFromFabricCorpus) dependsOn(modCorpus)
        description = "The Quilt mod corpus on the real dedicated server, up to the EULA check."
        launchTarget.set("dedicated_server")
        gameArgumentOverrides.set(listOf<String>())
        expectedOutput.set(
            listOf(
                corpusCounts("[Plexus Mod Loader] Foreign mods: 133 loaded, 80 not loaded", on26_1 = "[Plexus Mod Loader] Foreign mods: 116 loaded, 72 not loaded"),
                corpusCounts("[Plexus Mod Loader] Initialising 133 foreign mod(s)", "[Plexus Mod Loader] Initialising ", "[Plexus Mod Loader] Initialising 116 foreign mod(s)"),
                corpusCounts("[voicechat] Compatibility version 20", "[Plexus Mod Loader] Loaded mods per loader: "),
                "You need to agree to the EULA",
            ),
        )
        unexpectedOutput.addAll(quiltCorpusUnexpected)
    },
    // As Fabric mods do with NeoForge (corpusFabricNeoForge, ADR-0026 30): one Mixin serves the Quilt, Fabric and
    // NeoForge mods; a jar built for Quilt and NeoForge runs as a NeoForge mod, and the Quilt build of a mod whose
    // NeoForge build FML loads is left out (139).
    // More Beets 1.0 (a data pack built for Quilt and NeoForge, so NeoForge runs it) declares pack format 4 without
    // supported_formats; NeoForge 26.1.0.19-beta's ResourcePackLoader stops the game test server on it, with NeoForge
    // alone too (neoForgeProbe with only that jar, 2026-10-24), where 26.2.0.93 warns and reads it another way.
    scenarios.gameTest(
        "corpusQuiltNeoForge",
        quiltCorpus(true, besideHost = true).filter { it.name !in quiltBrokenUnderNeoForge } +
            neoForgeServerCorpus() +
            // NeoForge 21.1 and 20.4 (ADR-0043 point 10): no harness before 26.1, the hello mod FML constructs instead.
            if (neoForgeOnModLauncher) {
                modJars(":test-mods:neoforge-fml4-hello")
            } else {
                modJars(gameTestHarness, ":test-mods:neoforge-gametest-harness")
            },
    ) {
        dependsOn(modCorpus, modCorpusQuilt)
        modCorpusNeoForge?.let { dependsOn(it) }
        runsNeoForge()
        description = "The Quilt mod corpus with the corpus's NeoForge mods on the game test server."
        expectedOutput.addAll(
            "Fabric or Quilt mod(s) run together; one Mixin serves both (ADR-0026 30)",
            "share Fabric's Mixin",
            "[Plexus Mod Loader] Phase GAME_LAUNCH: NeoForge ",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        if (minecraft == "26.2") {
            // The 26.2 Quilt corpus's Cloth Config is the Fabric build; NeoForge's build cloth_config runs instead and
            // stands in for it (ADR-0026 37). Better Shulker Boxes, which needs it and Fabric API's interaction events
            // (loaded since the wraps of calls NeoForge replaced run on its calls, 2026-10-28), runs on it.
            expectedOutput.addAll(
                "loads its own build of it as cloth_config (the same ID as NeoForge spells it)",
                "mods that need cloth-config or cloth-config2 use NeoForge ",
                "Fabric mod bettershulker 1.5.1 (better-shulker-boxes-quilt-1.5.1.jar): EXPERIMENTAL - loaded",
            )
        }
        unexpectedOutput.addAll(quiltCorpusUnexpected + "PLEXUS-COMPAT-216")
        expectedFiles.add("universe/gametestworld/level.dat")
        // Fabric API's resource loader, which turns the Quilt mods into data packs (corpusQuilt), runs next to NeoForge
        // 26.x (2026-11-13: fabric-resource-loader-v0 loaded on 26.1, 26.2 and 26.3; on 2026-10-25 it was left out with
        // PLEXUS-COMPAT-224 and only mr_magic_items' pack was enabled on 26.2). The saved world enables NeoForge's mod
        // data and the data pack of every Quilt mod of quiltDataPacks that loads; the ones not enabled next to NeoForge
        // belong to mods that do not load there: Dwarfs and Giants 2.0.0 (its mixins meet NeoForge's patch, 224) and,
        // on 26.1 and 26.1.x, Gateway of Doom 2.1.0 (Fabric API's entity events are left out next to NeoForge 26.1, 111).
        val quiltDataPacksNotLoadedBesideNeoForge =
            listOf("dwarfsandgiants") + listOf("gateway_of_doom").filter { minecraft.startsWith("26.1") }
        val world = runDirectory.file("universe/gametestworld/level.dat")
        doLast {
            val level = GZIPInputStream(world.get().asFile.inputStream()).use { it.readBytes() }
                .toString(Charsets.ISO_8859_1)
            fun enabled(pack: String) = "\u0000${pack.length.toChar()}$pack" in level
            if (!enabled("mod_data")) {
                throw GradleException("corpusQuiltNeoForge: the saved world does not enable NeoForge's mod data")
            }
            val missing = quiltDataPacks.filter { !enabled(it) && it !in quiltDataPacksNotLoadedBesideNeoForge }
            if (missing.isNotEmpty()) {
                throw GradleException("corpusQuiltNeoForge: the saved world does not enable the data packs of $missing")
            }
            println("corpusQuiltNeoForge: the saved world enables NeoForge's mod data and the data packs of " +
                "${quiltDataPacks.filter(::enabled)} of the Quilt mods ${quiltDataPacks}")
        }
    },
    scenarios.gameTest(
        "corpusQuiltForge",
        quiltCorpus(true, besideHost = true) + gameTestCorpus("forge") + modJars(gameTestHarness),
    ) {
        dependsOn(modCorpus, modCorpusQuilt)
        classpath(forgeClassPath)
        description = "The Quilt mod corpus with the corpus's MinecraftForge mods on the game test server."
        // As Fabric mods do with Forge (corpusFabricForge, ADR-0021 G8): one Mixin serves the Quilt, Fabric and Forge
        // mods; a jar built for Quilt and Forge runs as a Forge mod (G6), and the Quilt build of a mod whose Forge build
        // MinecraftForge loads is left out (139).
        expectedOutput.addAll(
            // Fabric API modules whose mixins do not fit Forge's patch are not loaded, nor the mods that need them
            // (ADR-0030).
            // 2026-10-27: no Fabric API module is left out next to Forge any more; All Stacks Infinite (a redirect of a
            // call Forge makes an instance call) and Dwarfs and Giants (a shadow field whose type Forge changed) are (224).
            // 2026-11-01: as with corpusFabricForge, fabric-content-registries-v0 (224, Forge's fluid hooks) and
            // fabric-biome-api-v1 (112, Forge's ChunkGenerator.featuresPerStep, link check against the patched game
            // since 2026-10-29) are left out; the expected counts had not followed.
            // 2026-11-01: both run as Plexus Mod Loader's builds on Forge's hooks (ADR-0031), with the mods that need
            // them (120 -> 122 loaded; the copies the host modules stand for count once).
            // 2026-11-07: 4a97f8f6 gave fabric-rendering-fluids-v1 a build for Forge's hooks too (as corpusFabricForge,
            // 75 -> 74); the two copies nested in the corpus's two Fabric API jars count once now (123 -> 121 not loaded;
            // the same 122 mods load). Bisected 2026-11-07 (3ba1687d: 122 loaded, 123 not loaded; 4a97f8f6: 122, 121; the
            // commit between them, f47530b8, only releases 1.9.0): the two entries that went are the copy nested in
            // fabric-api-0.154.2+26.2.jar (PLEXUS-COMPAT-120/121, "inside ... which is not loaded") and its
            // "another copy of 'fabric-rendering-fluids-v1' is used" (PLEXUS-COMPAT-122); the host build stands for the
            // module now, so no nested copy is counted and the module's class tweaker and Mixin lines (129, 131) are
            // gone with it. Nothing else of the PLEXUS-COMPAT lines differs.
            corpusCounts("[Plexus Mod Loader] Foreign mods: 122 loaded, 121 not loaded", on26_1 = "[Plexus Mod Loader] Foreign mods: 103 loaded, 125 not loaded"),
            // FusionFix (Quilt) needs Fusion; Forge's build of Fusion, mostly the same classes, stands in for the Fabric
            // build it leaves out (ADR-0026 37).
            corpusCounts("mods that need fusion use MinecraftForge 26.2-65.1.10's build fusion 1.3.16", "share Fabric's Mixin"),
            corpusCounts("FusionFix has now started!", "share Fabric's Mixin"),
            corpusCounts(
                "MinecraftForge 26.2-65.1.10: 41 of 47 Forge mod file(s) meet their requirements; 6 left out",
                "MinecraftForge $minecraft-",
                "MinecraftForge 26.1-62.0.9: 24 of 40 Forge mod file(s) meet their requirements; 16 left out",
            ),
            corpusCounts("[Plexus Mod Loader] Loaded mods per loader: 0 Plexus, 51 Fabric, 71 Quilt, 42 Forge", "[Plexus Mod Loader] Loaded mods per loader: ", "[Plexus Mod Loader] Loaded mods per loader: 0 Plexus, 40 Fabric, 63 Quilt, 25 Forge"),
            corpusCounts("b-side-1.0.jar is built for several loaders (QUILT and Forge); MinecraftForge runs it", "share Fabric's Mixin"),
            corpusCounts("PLEXUS-COMPAT-139 Quilt mod voicechat (voicechat-quilt-2.6.25+26.2.jar) is NOT loaded: MinecraftForge 26.2-65.1.10 loads its own build of voicechat", "share Fabric's Mixin"),
            "share Fabric's Mixin",
            "Forge mod loading, version ",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.addAll(quiltCorpusUnexpected)
    },
)

// Real Quilt Loader, not Plexus Mod Loader, on the vanilla dedicated server with the Quilt corpus (Quilt full support Q10):
// first the mods the Quilt-only builds require (the base), which must reach the EULA check, then each Quilt-only build
// on top of the base, the way a player installs it. The report (build/reports/plexus/quilt-loader-reference-<version>.txt)
// says for each whether Quilt Loader reaches the EULA check, and with how many mods, or Quilt Loader's own error lines,
// to compare with what Plexus Mod Loader loads (docs/COMPATIBILITY.md). Headless, network on the first run.
val quiltLoaderReferenceClasspath = configurations.create("quiltLoaderReference") {
    isCanBeConsumed = false
    isTransitive = false
}
dependencies {
    // The libraries of Quilt Loader's own launcher profile (meta.quiltmc.org/v3/versions/loader/<game>/<loader>/server).
    quiltLoaderReferenceClasspath(libs.sponge.mixin)
    quiltLoaderReferenceClasspath(libs.quilt.json5)
    quiltLoaderReferenceClasspath(libs.quilt.reference.asm)
    quiltLoaderReferenceClasspath(libs.quilt.reference.asm.analysis)
    quiltLoaderReferenceClasspath(libs.quilt.reference.asm.commons)
    quiltLoaderReferenceClasspath(libs.quilt.reference.asm.tree)
    quiltLoaderReferenceClasspath(libs.quilt.reference.asm.util)
    quiltLoaderReferenceClasspath(libs.quilt.config)
    quiltLoaderReferenceClasspath(libs.quilt.loader)
    // Before 26.1 the profile also lists FabricMC's intermediary for the game version: Quilt Loader runs the obfuscated
    // jar and maps mods from intermediary names to it.
    if (minecraft.startsWith("1.")) {
        quiltLoaderReferenceClasspath("net.fabricmc:intermediary:$minecraft")
    }
}
val quiltCorpusLock = layout.projectDirectory.file("compat/mod-corpus-quilt-$minecraft.json").asFile
/** The jar files of the Quilt corpus whose lock entry's reason matches [quiltOnly] (a Quilt-only build, or required). */
fun quiltCorpusJars(quiltOnly: Boolean): FileCollection = files(corpusRoot.map { root ->
    if (!quiltCorpusLock.exists()) {
        listOf<File>()
    } else {
        @Suppress("UNCHECKED_CAST")
        val mods = (groovy.json.JsonSlurper().parse(quiltCorpusLock) as Map<String, Any>)["mods"] as List<Map<String, Any>>
        mods.filter { it.containsKey("file") && (it["reason"] == "quilt-only") == quiltOnly }
            .map { root.dir("quilt").file(it["file"] as String).asFile }
    }
})
tasks.register<dev.plexusmodloader.devtools.gradle.minecraft.QuiltLoaderReferenceTask>("quiltLoaderReference") {
    group = "verification"
    description = "Runs real Quilt Loader on the vanilla dedicated server with each mod of the Quilt corpus (network on the first run)."
    dependsOn(modCorpusQuilt)
    launchSpecFile.set(tasks.named<dev.plexusmodloader.devtools.gradle.minecraft.PrepareMinecraftTask>("prepareMinecraftServer")
        .flatMap { it.launchSpecFile })
    quiltLoaderClasspath.from(quiltLoaderReferenceClasspath)
    if (minecraft.startsWith("1.")) {
        // The server jar out of Mojang's bundler, before it is remapped to Mojang's names (ADR-0019).
        gameJar.set(File(gradle.gradleUserHomeDir, "caches/plexus-minecraft/versions/$minecraft/server/versions/$minecraft/server-$minecraft.jar"))
    }
    // -PquiltReferenceWith=<file globs, comma-separated> makes those corpus jars the base instead of every required
    // jar (for example Quilted Fabric API, which then stands for Fabric API as with Quilt Loader, and the libraries of
    // the mods to check), and -PquiltReferenceOnly=<file globs> runs only those jars on top, instead of every Quilt-only
    // build.
    val with = providers.gradleProperty("quiltReferenceWith").map { it.split(',').map(String::trim) }
    val only = providers.gradleProperty("quiltReferenceOnly").map { it.split(',').map(String::trim) }
    val withJars = files(corpusRoot.map { it.dir("quilt").asFileTree.matching { include(with.getOrElse(listOf("none"))) } })
    base.from(if (with.isPresent) withJars else quiltCorpusJars(false))
    eachAlone.from(quiltCorpusJars(true).filter { jar ->
        jar !in withJars.files && (!only.isPresent || only.get().any { glob ->
            glob.split('*').joinToString(".*") { Regex.escape(it) }.toRegex().matches(jar.name)
        })
    })
    javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
    runDirectory.set(layout.buildDirectory.dir("plexus/quilt-loader-reference/$minecraft"))
    reportFile.set(layout.buildDirectory.file("reports/plexus/quilt-loader-reference-$minecraft.txt"))
}

// A Fabric mod's own fluid with fabric-content-registries-v0's behaviour: drowning, swimming, sinking slowly, a boat at
// the bottom staying there and one on the surface floating, each as in water (the test mod puts the same entities in
// water to compare). On 26.2 and 26.3, alone, next to MinecraftForge and next to NeoForge, where the module runs as
// Plexus Mod Loader's build (ADR-0031).
val fabricFluidMod = modJars(":test-mods:fabric-custom-fluid")
val fabricFluidLines = listOf(
    "[fabric_custom_fluid] pig air supply before: 300 of 300",
    "[fabric_custom_fluid] pig eyes in fabric_custom_fluid:sludge: true",
    "[fabric_custom_fluid] pig lost air in sludge after 3 ticks: true",
    "[fabric_custom_fluid] sprinting pig swims in sludge after 5 ticks: true",
    "[fabric_custom_fluid] armor stand sank less than a block in sludge in 10 ticks: true",
    "[fabric_custom_fluid] boat at the bottom of sludge stays there as in water after 10 ticks: true",
    "[fabric_custom_fluid] boat on the surface of sludge floats as on water after 10 ticks: true",
)

// fabric-biome-api-v1's modifications and the fluid above, on 26.2 and 26.3, alone and next to MinecraftForge (where
// both modules run as Plexus Mod Loader's builds, ADR-0031).
val fabricBiomeAndFluidMods = modJars(":test-mods:fabric-biome-modification") + fabricFluidMod
val fabricBiomeAndFluidLines = fabricFluidLines + listOf(
    "[fabric_biome_modification] nether wastes generation settings have minecraft:patch_cactus_desert: true",
    // 26.3's game test server makes the nether flat too; its generator then places no biome features to check.
    if (minecraft == "26.2") {
        "[fabric_biome_modification] nether features per step have minecraft:patch_cactus_desert: true"
    } else {
        "[fabric_biome_modification] the nether generator is flat; it places no biome features"
    },
    "[fabric_biome_modification] plains base temperature: 1.25",
    "[fabric_biome_modification] plains temperature sent to clients: 1.25",
)

// Real Fabric API (from the corpus) used by the fabric-api-events test mod: a fake player breaks blocks with
// PlayerBlockBreakEvents listeners, recipes sit behind Fabric resource conditions, a crafting remainder is read through
// the stack. The same lines without and with MinecraftForge, whose patch moved the code Fabric API hooks there
// (ADR-0021 G8). Next to Forge the modules whose mixins do not fit Forge's patch are not loaded (ADR-0030).
val fabricApiEvents = if (minecraft == "26.2") {
    val mods = files(corpusRoot.map { it.dir("fabric").asFileTree.matching { include("fabric-api-*.jar") } }) +
        modJars(":test-mods:fabric-api-events", gameTestHarness)
    val lines = listOf(
        "[fabric_api_events] PlayerBlockBreakEvents.BEFORE minecraft:stone, block entity none",
        "[fabric_api_events] PlayerBlockBreakEvents.AFTER minecraft:stone, block entity none",
        "[fabric_api_events] survival destroyBlock(minecraft:stone) = true, block left: minecraft:air",
        "[fabric_api_events] PlayerBlockBreakEvents.BEFORE minecraft:chest, block entity minecraft:chest",
        "[fabric_api_events] PlayerBlockBreakEvents.AFTER minecraft:chest, block entity minecraft:chest",
        "[fabric_api_events] survival destroyBlock(minecraft:chest) = true, block left: minecraft:air",
        "[fabric_api_events] PlayerBlockBreakEvents.BEFORE minecraft:obsidian, block entity none",
        "[fabric_api_events] PlayerBlockBreakEvents.CANCELED minecraft:obsidian, block entity none",
        "[fabric_api_events] survival destroyBlock(minecraft:obsidian) = false, block left: minecraft:obsidian",
        "[fabric_api_events] PlayerBlockBreakEvents.BEFORE minecraft:dirt, block entity none",
        "[fabric_api_events] PlayerBlockBreakEvents.AFTER minecraft:dirt, block entity none",
        "[fabric_api_events] creative destroyBlock(minecraft:dirt) = true, block left: minecraft:air",
        "[fabric_api_events] FabricBlockState.getAppearance(minecraft:stone) = minecraft:stone",
        "[fabric_api_events] FabricBlockState.getProvidedEnchantmentPower(minecraft:bookshelf) = 1.0",
        "[fabric_api_events] enchanting table offers minecraft:sharpness for minecraft:diamond_sword: false",
        "[fabric_api_events] enchanting table offers minecraft:sharpness for minecraft:iron_sword: true",
        "[fabric_api_events] default max stack size of minecraft:stick: 16",
        "[fabric_api_events] recipe behind a met Fabric condition loaded: true",
        "[fabric_api_events] recipe behind an unmet Fabric condition loaded: false",
        "[fabric_api_events] crafting remainder of a lava bucket: minecraft:bucket",
        "All 1 required tests passed",
    )
    // fabric-registry-sync-v0's dynamic registry, fabric-object-builder-api-v1's builders,
    // fabric-resource-conditions-api-v1 on a mod's own JSON reload listener, fabric-entity-events-v1's sleep events,
    // fabric-data-generation-api-v1's tags provider and fabric-menu-api-v1's extended menus, on all three setups.
    val registrySyncMods = mods + modJars(
        ":test-mods:fabric-dynamic-registry",
        ":test-mods:fabric-object-builder",
        ":test-mods:fabric-resource-conditions",
        ":test-mods:fabric-entity-events",
        ":test-mods:fabric-data-generation",
        ":test-mods:fabric-menu",
    )
    val registrySyncLines = listOf(
        "[fabric_menu] openMenu with an ExtendedMenuProvider opened fabric_menu:sample: true",
        "[fabric_menu] screen opening data requests: 1",
        "[fabric_menu] screen opening data requests with a SimpleMenuProvider around it: 2",
        "[fabric_data_generation] tags provider wrote data/fabric_data_generation/tags/item/sample.json",
        "[fabric_data_generation] replace: true",
        "[fabric_data_generation] values: [\"minecraft:stick\",\"#minecraft:planks\"]",
        "[fabric_data_generation] minecraft:apple is listed for removal: true",
        "[fabric_entity_events] MODIFY_SLEEPING_DIRECTION at the bed: north",
        "[fabric_entity_events] ALLOW_SETTING_SPAWN at the bed",
        "[fabric_entity_events] ALLOW_NEARBY_MONSTERS at the bed, vanilla result: false",
        "[fabric_entity_events] ALLOW_SLEEPING at the bed",
        "[fabric_resource_conditions] reload listener loaded: {fabric_resource_conditions:met=met, fabric_resource_conditions:plain=plain}",
        "[fabric_resource_conditions] recipe behind a met Fabric condition loaded: true",
        "[fabric_resource_conditions] recipe behind an unmet Fabric condition loaded: false",
        "[fabric_dynamic_registry] DynamicRegistrySetupCallback sees fabric_dynamic_registry:demo: true",
        "[fabric_dynamic_registry] fabric_dynamic_registry:demo has fabric_dynamic_registry:sample = hello",
        "[fabric_object_builder] default max health of minecraft:zombie: 42.0",
        "[fabric_object_builder] minecraft:furnace block entity type accepts minecraft:smoker: true",
        "[fabric_object_builder] entity data serializer fabric_object_builder:counter registered: true",
        "[fabric_object_builder] mob attributes built in onInitialize, max health: 20.0",
    )
    // fabric-content-registries-v0 on all three setups; next to NeoForge and MinecraftForge it runs as Plexus Mod Loader's
    // build on the host's hooks (ADR-0031).
    val contentRegistriesMods = modJars(
        ":test-mods:fabric-content-registries",
        ":test-mods:fabric-oxidizable-blocks",
    )
    val contentRegistriesLines = listOf(
        "[fabric_content_registries] composter level after a stick: 1",
        "[fabric_content_registries] burn duration of minecraft:bone: 1600",
        "[fabric_content_registries] iron axe on minecraft:bone_block leaves minecraft:basalt",
        "[fabric_content_registries] iron hoe on minecraft:clay leaves minecraft:farmland",
        "[fabric_oxidizable_blocks] next weathering stage of minecraft:stone: minecraft:cobblestone",
        "[fabric_oxidizable_blocks] first weathering stage of minecraft:cobblestone: minecraft:stone",
        "[fabric_oxidizable_blocks] iron axe on minecraft:cobblestone leaves minecraft:stone",
        "[fabric_oxidizable_blocks] honeycomb on minecraft:sandstone leaves minecraft:smooth_sandstone",
        "[fabric_oxidizable_blocks] iron axe on minecraft:smooth_sandstone leaves minecraft:sandstone",
    )
    listOf(
        scenarios.gameTest(
            "fabricApiGameTest",
            registrySyncMods + contentRegistriesMods + fabricBiomeAndFluidMods,
        ) {
            dependsOn(modCorpus)
            description = "Real Fabric API's block break events, resource conditions and crafting remainders on the vanilla game."
            expectedOutput.addAll(lines)
            expectedOutput.addAll(registrySyncLines)
            expectedOutput.addAll(contentRegistriesLines)
            expectedOutput.addAll(fabricBiomeAndFluidLines)
        },
        scenarios.gameTest(
            "forgeFabricApiGameTest",
            registrySyncMods + contentRegistriesMods + fabricBiomeAndFluidMods,
        ) {
            dependsOn(modCorpus)
            classpath(forgeClassPath)
            systemProperty("plexus.forge", "always")
            description = "Real Fabric API with MinecraftForge: every module loaded, biome API and content registries as Plexus Mod Loader's builds on Forge's hooks."
            expectedOutput.addAll(lines)
            expectedOutput.addAll(registrySyncLines)
            expectedOutput.addAll(contentRegistriesLines)
            expectedOutput.addAll(fabricBiomeAndFluidLines)
            // Forge fills RegistryDataLoader.WORLDGEN_REGISTRIES after Fabric API copied it; a bridge keeps Forge's.
            expectedOutput.add("fills Lnet/minecraft/resources/RegistryDataLoader;WORLDGEN_REGISTRIES")
            expectedOutput.addAll(
                "Fabric mod fabric_api_events 1.0.0 (fabric-api-events-",
                "Forge mod loading, version 65.1.10",
                "useCustomEnchantingChecks into net/minecraft/world/item/enchantment/EnchantmentHelper",
                // Forge moved the air supply and fluid jump code into FluidType hooks, and made the generator's
                // features per step a ClearableLazy: these modules run as Plexus Mod Loader's builds (ADR-0031).
                "runs its build on the host's hooks instead (ADR-0031): fabric-content-registries-v0-11.3.2+plexus.forge.26.2.jar",
                "loads next to the host but does not work there as it does under Fabric Loader; Plexus Mod Loader runs"
                    + " its build on the host's hooks instead (ADR-0031): fabric-biome-api-v1-18.0.6+plexus.forge.26.2.jar",
            )
            unexpectedOutput.addAll(
                "PLEXUS-COMPAT-225",
                "Critical injection failure",
                "are NOT loaded, because Plexus Mod Loader cannot run them as written",
            )
        },
        // The same lines next to NeoForge, whose patch moved the code Fabric API hooks (ADR-0026 30): resource
        // conditions through NeoForge's conditional codec, block break events through events-interaction. The item
        // module is left out there (224); the remainder line then comes from NeoForge's own stack call.
        // NeoForge starts only with a NeoForge mod file in the game; the harness is one.
        scenarios.gameTest(
            "neoForgeFabricApiGameTest",
            registrySyncMods + contentRegistriesMods + fabricBiomeAndFluidMods + modJars(":test-mods:neoforge-gametest-harness"),
        ) {
            dependsOn(modCorpus)
            runsNeoForge()
            description = "Real Fabric API's block break events, resource conditions and crafting remainders next to NeoForge."
            expectedOutput.addAll(lines)
            expectedOutput.addAll(registrySyncLines)
            expectedOutput.addAll(contentRegistriesLines)
            expectedOutput.addAll(fabricBiomeAndFluidLines)
            expectedOutput.addAll(
                "Fabric mod fabric_api_events 1.0.0 (fabric-api-events-",
                "[Plexus Mod Loader] Phase GAME_LAUNCH: NeoForge ",
                "@Inject skipData into net/minecraft/server/packs/resources/SimpleJsonResourceReloadListener",
                // These modules run as Plexus Mod Loader's builds on NeoForge's hooks (ADR-0031).
                "runs its build on the host's hooks instead (ADR-0031): fabric-block-api-v1-3.1.0+plexus.neoforge.26.2.jar",
                // NeoForge keeps the generator's features per step in a Lazy its biome modifiers cast to.
                "loads next to the host but does not work there as it does under Fabric Loader; Plexus Mod Loader runs"
                    + " its build on the host's hooks instead (ADR-0031): fabric-biome-api-v1-18.0.6+plexus.neoforge.26.2.jar",
                "runs its build on the host's hooks instead (ADR-0031): fabric-item-api-v1-14.5.0+plexus.neoforge.26.2.jar",
                "runs its build on the host's hooks instead (ADR-0031): fabric-registry-sync-v0-7.1.1+plexus.neoforge.26.2.jar",
                "runs its build on the host's hooks instead (ADR-0031): fabric-content-registries-v0-11.3.2+plexus.neoforge.26.2.jar",
                "runs its build on the host's hooks instead (ADR-0031): fabric-data-generation-api-v1-25.6.0+plexus.neoforge.26.2.jar",
                // The original menu module fits NeoForge's patch: its injections follow ServerPlayer.openMenu's body into the
                // overload NeoForge added (PLEXUS-COMPAT-226), and the client probe's extended menu works with it.
                "PLEXUS-COMPAT-226 Fabric mod fabric-menu-api-v1 (fabric-menu-api-v1.mixins.json, ServerPlayerMixin): @Inject fabric_storeOpenedMenu",
                // The original object builder loads there, but its attribute modifications do not reach the game.
                "loads next to the host but does not work there as it does under Fabric Loader; Plexus Mod Loader runs"
                    + " its build on the host's hooks instead (ADR-0031): fabric-object-builder-api-v1-24.1.1+plexus.neoforge.26.2.jar",
            )
            unexpectedOutput.addAll("PLEXUS-COMPAT-225", "Critical injection failure")
        },
        // Path A of docs/plans/FABRIC_API_ON_HOST.md: the player put Forgified Fabric API (the build pinned in
        // compat/connector-reference-26.2.json) next to NeoForge instead of Fabric API. Its 47 nested modules are NeoForge
        // mods FML runs, and they meet the test mod's Fabric API dependencies (fabric:provides, 122).
        // - Its resource loader makes no packs for mods FML does not load (ModResourcePackCreator.loadPacks registers only
        //   the built-in packs), so Plexus Mod Loader makes the Fabric mod's pack (ForeignModPacks, ADR-0043); before
        //   that, the recipes behind Fabric conditions were not read at all (1585 recipes instead of 1586, 2026-10-29).
        // - Its PlayerBlockBreakEvents.AFTER injection sits in NeoForge's removeBlock at Block.destroy and reads the block
        //   entity there, after BlockState.onDestroyedByPlayer has removed the block, so a chest's AFTER has none. Fabric
        //   API's own build captures the block entity before the break. Judged from the bytecode (IBlockExtension sets
        //   the fluid's block there), not run on NeoForge without Plexus Mod Loader; Plexus Mod Loader does not change a
        //   NeoForge mod's code.
        // - Its IItemExtensionMixin.isPrimaryItemFor asks EnchantmentEvents.ALLOW_ENCHANTING but only ever turns
        //   NeoForge's answer to true, so a listener's FALSE does not take sharpness off the enchanting table's offers
        //   for a diamond sword. Plexus Mod Loader's
        //   build of the item module (plexus-fabric-api-neoforge-v26_2) asks it first, as Fabric API does.
        scenarios.gameTest(
            "neoForgeForgifiedFabricApiGameTest",
            files(corpusRoot.map { it.dir("connector").asFileTree.matching { include("forgified-fabric-api-*.jar") } }) +
                // No fabric-gametest-harness: Forgified Fabric API's registry sync is a NeoForge mod, and the registries
                // freeze as NeoForge freezes them.
                modJars(":test-mods:fabric-api-events", ":test-mods:neoforge-gametest-harness"),
        ) {
            dependsOn("modCorpusConnector")
            runsNeoForge()
            description = "Real Fabric API's block break events, resource conditions and crafting remainders next to NeoForge, served by Forgified Fabric API instead of Fabric API."
            val forgifiedDifferences = mapOf(
                "[fabric_api_events] PlayerBlockBreakEvents.AFTER minecraft:chest, block entity minecraft:chest" to
                    "[fabric_api_events] PlayerBlockBreakEvents.AFTER minecraft:chest, block entity none",
                "[fabric_api_events] enchanting table offers minecraft:sharpness for minecraft:diamond_sword: false" to
                    "[fabric_api_events] enchanting table offers minecraft:sharpness for minecraft:diamond_sword: true",
            )
            check(forgifiedDifferences.keys.all { it in lines }) { "fabric_api_events' expected lines were edited" }
            expectedOutput.addAll(lines.map { forgifiedDifferences[it] ?: it })
            unexpectedOutput.addAll(forgifiedDifferences.keys)
            expectedOutput.addAll(
                "Fabric mod fabric_api_events 1.0.0 (fabric-api-events-",
                "Forgified Fabric API",
                "[Plexus Mod Loader] Adding resource and data packs for 1 Fabric and Quilt mods not made by NeoForge 26.2.0.95's fabric-resource-loader-v0",
            )
            unexpectedOutput.addAll("PLEXUS-COMPAT-225", "Critical injection failure", "PLEXUS-COMPAT-114")
        },
    )
} else if (minecraft == "26.3") {
    // On 26.3, Fabric API's block, item, registry sync, object builder, content registries, resource conditions and
    // data generation, menu and entity events modules alone and next to NeoForge, where Plexus Mod Loader's builds of
    // them run (ADR-0031). fabric-api-events, written for 26.2, is not used.
    val mods = files(corpusRoot.map { it.dir("fabric").asFileTree.matching { include("fabric-api-*.jar") } }) +
        modJars(
            ":test-mods:fabric-block-item",
            ":test-mods:fabric-dynamic-registry",
            ":test-mods:fabric-object-builder",
            ":test-mods:fabric-oxidizable-blocks",
            ":test-mods:fabric-resource-conditions",
            ":test-mods:fabric-data-generation",
            ":test-mods:fabric-menu",
            ":test-mods:fabric-entity-events",
            gameTestHarness,
        )
    val lines = listOf(
        "[fabric_entity_events] MODIFY_SLEEPING_DIRECTION at the bed: north",
        "[fabric_entity_events] ALLOW_SETTING_SPAWN at the bed",
        "[fabric_entity_events] ALLOW_NEARBY_MONSTERS at the bed, vanilla result: false",
        "[fabric_entity_events] ALLOW_SLEEPING at the bed",
        "[fabric_menu] openMenu with an ExtendedMenuProvider opened fabric_menu:sample: true",
        "[fabric_menu] screen opening data requests: 1",
        "[fabric_menu] screen opening data requests with a SimpleMenuProvider around it: 2",
        "[fabric_resource_conditions] reload listener loaded: {fabric_resource_conditions:met=met, fabric_resource_conditions:plain=plain}",
        "[fabric_resource_conditions] recipe behind a met Fabric condition loaded: true",
        "[fabric_resource_conditions] recipe behind an unmet Fabric condition loaded: false",
        "[fabric_data_generation] tags provider wrote data/fabric_data_generation/tags/item/sample.json",
        "[fabric_data_generation] replace: true",
        "[fabric_data_generation] values: [\"minecraft:stick\",\"#minecraft:planks\"]",
        "[fabric_data_generation] minecraft:apple is listed for removal: true",
        "[fabric_block_item] FabricBlockState.getAppearance(minecraft:stone) = minecraft:stone",
        "[fabric_block_item] FabricBlockState.getProvidedEnchantmentPower(minecraft:bookshelf) = 1.0",
        "[fabric_block_item] enchanting table offers minecraft:sharpness for minecraft:diamond_sword: false",
        "[fabric_block_item] enchanting table offers minecraft:sharpness for minecraft:iron_sword: true",
        "[fabric_block_item] default max stack size of minecraft:stick: 16",
        "[fabric_dynamic_registry] DynamicRegistrySetupCallback sees fabric_dynamic_registry:demo: true",
        "[fabric_dynamic_registry] fabric_dynamic_registry:demo has fabric_dynamic_registry:sample = hello",
        "[fabric_object_builder] default max health of minecraft:zombie: 42.0",
        "[fabric_object_builder] minecraft:furnace block entity type accepts minecraft:smoker: true",
        "[fabric_object_builder] entity data serializer fabric_object_builder:counter registered: true",
        "[fabric_object_builder] mob attributes built in onInitialize, max health: 20.0",
        "[fabric_oxidizable_blocks] next weathering stage of minecraft:stone: minecraft:cobblestone",
        "[fabric_oxidizable_blocks] first weathering stage of minecraft:cobblestone: minecraft:stone",
        "[fabric_oxidizable_blocks] iron axe on minecraft:cobblestone leaves minecraft:stone",
        "[fabric_oxidizable_blocks] honeycomb on minecraft:sandstone leaves minecraft:smooth_sandstone",
        "[fabric_oxidizable_blocks] iron axe on minecraft:smooth_sandstone leaves minecraft:sandstone",
        "All 1 required tests passed",
    )
    listOf(
        scenarios.gameTest("fabricApiGameTest", mods + fabricBiomeAndFluidMods) {
            dependsOn(modCorpus)
            description = "Real Fabric API's block, item, registry sync, object builder, content registries, resource conditions, data generation, menu, entity events and biome modules on the vanilla game."
            expectedOutput.addAll(lines)
            expectedOutput.addAll(fabricBiomeAndFluidLines)
        },
        // Next to MinecraftForge 26.3, where the biome API and the content registries run as Plexus Mod Loader's builds
        // (ADR-0031) and the other modules as they are.
        scenarios.gameTest("forgeFabricApiGameTest", mods + fabricBiomeAndFluidMods) {
            dependsOn(modCorpus)
            classpath(forgeClassPath)
            systemProperty("plexus.forge", "always")
            description = "Real Fabric API with MinecraftForge 26.3: every module loaded, biome API and content registries as Plexus Mod Loader's builds on Forge's hooks."
            expectedOutput.addAll(lines)
            expectedOutput.addAll(fabricBiomeAndFluidLines)
            expectedOutput.addAll(
                "Forge mod loading, version 66.1.13",
                "runs its build on the host's hooks instead (ADR-0031): fabric-content-registries-v0-15.0.6+plexus.forge.26.3.jar",
                "loads next to the host but does not work there as it does under Fabric Loader; Plexus Mod Loader runs"
                    + " its build on the host's hooks instead (ADR-0031): fabric-biome-api-v1-20.1.1+plexus.forge.26.3.jar",
            )
            unexpectedOutput.addAll(
                "PLEXUS-COMPAT-225",
                "Critical injection failure",
                "are NOT loaded, because Plexus Mod Loader cannot run them as written",
            )
        },
        scenarios.gameTest("neoForgeFabricApiGameTest", mods + fabricBiomeAndFluidMods + modJars(":test-mods:neoforge-gametest-harness")) {
            dependsOn(modCorpus)
            runsNeoForge()
            description = "Real Fabric API's block, item, registry sync, object builder, content registries, resource conditions, data generation, menu and entity events modules next to NeoForge."
            expectedOutput.addAll(lines)
            expectedOutput.addAll(fabricBiomeAndFluidLines)
            expectedOutput.addAll(
                "runs its build on the host's hooks instead (ADR-0031): fabric-block-api-v1-3.1.0+plexus.neoforge.26.3.jar",
                "loads next to the host but does not work there as it does under Fabric Loader; Plexus Mod Loader runs"
                    + " its build on the host's hooks instead (ADR-0031): fabric-biome-api-v1-20.1.1+plexus.neoforge.26.3.jar",
                "runs its build on the host's hooks instead (ADR-0031): fabric-item-api-v1-14.8.0+plexus.neoforge.26.3.jar",
                "runs its build on the host's hooks instead (ADR-0031): fabric-registry-sync-v0-8.0.4+plexus.neoforge.26.3.jar",
                "runs its build on the host's hooks instead (ADR-0031): fabric-content-registries-v0-15.0.6+plexus.neoforge.26.3.jar",
                "runs its build on the host's hooks instead (ADR-0031): fabric-resource-conditions-api-v1-6.2.0+plexus.neoforge.26.3.jar",
                "runs its build on the host's hooks instead (ADR-0031): fabric-data-generation-api-v1-27.4.2+plexus.neoforge.26.3.jar",
                // The original menu module fits NeoForge's patch: its injections follow ServerPlayer.openMenu's body into the
                // overload NeoForge added (PLEXUS-COMPAT-226), and the client probe's extended menu works with it.
                "PLEXUS-COMPAT-226 Fabric mod fabric-menu-api-v1 (fabric-menu-api-v1.mixins.json, ServerPlayerMixin): @Inject fabric_storeOpenedMenu",
                "runs its build on the host's hooks instead (ADR-0031): fabric-entity-events-v1-6.0.4+plexus.neoforge.26.3.jar",
                "loads next to the host but does not work there as it does under Fabric Loader; Plexus Mod Loader runs"
                    + " its build on the host's hooks instead (ADR-0031): fabric-object-builder-api-v1-24.1.12+plexus.neoforge.26.3.jar",
            )
            unexpectedOutput.addAll("PLEXUS-COMPAT-225", "Critical injection failure")
        },
    )
} else {
    emptyList()
}

// Two parts of Plexus Mod Loader's builds of Fabric API's modules for NeoForge (ADR-0031): an item's own equipment slot,
// which stopped the game with a ClassCastException, and on 26.3 the attribute the save data check reads.
if (minecraft == "26.2" || minecraft == "26.3") {
    scenarios.gameTest(
        "fabricApiHostCheck",
        files(corpusRoot.map { it.dir("fabric").asFileTree.matching { include("fabric-api-*.jar") } }) +
            modJars(":test-mods:fabric-api-host-check", gameTestHarness, ":test-mods:neoforge-gametest-harness"),
    ) {
        dependsOn(modCorpus)
        runsNeoForge()
        description = "Real Fabric API's equipment slot of an item and save data check next to NeoForge."
        expectedOutput.addAll(
            "[fabric_api_host_check] save data check covers items: " +
                if (minecraft == "26.3") "true" else "not in this version",
            "[fabric_api_host_check] hat slot: head",
            "All 1 required tests passed",
        )
    }
}

// Real Fabric API data generation (-Dfabric-api.datagen): the dedicated server start runs fabric-datagen-run's
// fabric-datagen entrypoint instead of the server. Its providers write an item tag, a chest loot table, an English
// translation and a shapeless recipe with its advancement; the task reads the files back. Not next to NeoForge: its
// patched net.minecraft.server.Main checks the EULA before it creates DedicatedServerSettings, where Fabric API starts
// data generation, and Plexus Mod Loader never accepts the EULA.
if (minecraft == "26.2" || minecraft == "26.3") {
    val datagenMods = files(corpusRoot.map { it.dir("fabric").asFileTree.matching { include("fabric-api-*.jar") } }) +
        modJars(":test-mods:fabric-datagen-run")
    val name = "fabricDatagenRun"
    val output = layout.buildDirectory.dir("plexus/datagen-run/$minecraft")
    run {
        scenarios.gameTest(name, datagenMods) {
            dependsOn(modCorpus)
            description = "Runs real Fabric API's data generation (fabric-api.datagen) at a dedicated server start."
            launchTarget.set("dedicated_server")
            gameArgumentOverrides.set(listOf<String>())
            val outputPath = output.get().asFile
            systemProperty("fabric-api.datagen", "true")
            systemProperty("fabric-api.datagen.output-dir", outputPath.absolutePath)
            systemProperty("fabric-api.datagen.modid", "fabric_datagen_run")
            doFirst { outputPath.deleteRecursively() }
            expectedOutput.set(listOf("[fabric_datagen_run] onInitializeDataGenerator"))
            unexpectedOutput.addAll(
                "PLEXUS-COMPAT-225",
                "Failed to run data generation",
                "You need to agree to the EULA",
                "Critical injection failure",
            )
            doLast {
                val generated = outputPath.walkTopDown().filter { it.isFile }
                    .associate { it.relativeTo(outputPath).invariantSeparatorsPath to it.readText() }
                generated.keys.sorted().forEach { println("$name: generated $it") }
                val wanted = mapOf(
                    "data/fabric_datagen_run/tags/item/sample.json" to "minecraft:stick",
                    "data/fabric_datagen_run/loot_table/chests/sample.json" to "minecraft:diamond",
                    "assets/fabric_datagen_run/lang/en_us.json" to "\"fabric_datagen_run.sample\": \"Sample\"",
                    "data/fabric_datagen_run/recipe/ladder.json" to "minecraft:ladder",
                    "data/fabric_datagen_run/advancement/recipes/misc/ladder.json" to "has_stick",
                )
                for ((path, text) in wanted) {
                    val content = generated[path]
                        ?: throw GradleException("$name: data generation did not write $path (wrote ${generated.keys.sorted()})")
                    if (text !in content) {
                        throw GradleException("$name: $path does not hold $text:\n$content")
                    }
                }
                println("$name: data generation wrote the tag, loot table, translation, recipe and advancement")
            }
        }
    }
}

// Diagnosis aid, not part of any check: the game test server with every jar of -PmodProbeDir=<folder>, such as a
// subset of the corpus while looking for the mod that breaks a run.
// -PmodProbeTarget=dedicated_server starts net.minecraft.server.Main instead, which stops at the EULA check.
providers.gradleProperty("modProbeDir").orNull?.let { folder ->
    scenarios.gameTest("modProbe", files(fileTree(folder) { include("*.jar") })) {
        // -PmodProbeForge: with MinecraftForge's file system jars on the class path, as the Forge scenarios run.
        if (providers.gradleProperty("modProbeForge").isPresent) {
            classpath(forgeClassPath)
        }
        if (providers.gradleProperty("modProbeTarget").orNull == "dedicated_server") {
            launchTarget.set("dedicated_server")
            gameArgumentOverrides.set(listOf<String>())
            expectedOutput.set(listOf("You need to agree to the EULA"))
        }
    }
}

// Diagnosis aid that opens a game window, not part of any check: the world clientWorldReloadTest opens, with the
// fabric-mixin test mod and every jar of -PclientProbeDir=<folder> (real Fabric mods). Run it alone, after the
// headless checks (AGENTS.md).
// One client verification scenario: every windowed client task reloads the world saved by worldCreateSaveTest through
// clientWorldReloadTest's launch spec, class path, JDK and transform cache; only the mods, the world name, the run
// folder and the expected lines differ.
fun clientWorldReload(name: String, configure: dev.plexusmodloader.devtools.gradle.minecraft.ClientWorldReloadTask.() -> Unit) {
    tasks.register<dev.plexusmodloader.devtools.gradle.minecraft.ClientWorldReloadTask>(name) {
        group = "verification"
        val reload = tasks.named<dev.plexusmodloader.devtools.gradle.minecraft.ClientWorldReloadTask>("clientWorldReloadTest")
        dependsOn("worldCreateSaveTest", "prepareMinecraftClient")
        launchSpecFile.set(reload.flatMap { it.launchSpecFile })
        // Through a Callable: reload.map would open clientWorldReloadTest's window first.
        classpath.from(Callable { reload.get().classpath })
        javaLauncher.set(reload.flatMap { it.javaLauncher })
        sourceWorld.set(reload.flatMap { it.sourceWorld })
        transformCacheDirectory.set(reload.flatMap { it.transformCacheDirectory })
        configure()
    }
}

providers.gradleProperty("clientProbeDir").orNull?.let { folder ->
    clientWorldReload("clientModProbe") {
        description = "Opens the saved world in the client with real Fabric mods from -PclientProbeDir (opens a window)."
        devModJars.from(modJars(":test-mods:fabric-mixin"))
        devModJars.from(fileTree(folder) { include("*.jar") })
        worldName.set("plexus_fabric_probe")
        runDirectory.set(layout.buildDirectory.dir("plexus/client-mod-probe"))
        timeoutSeconds.set(300)
        expectedOutput.addAll(
            "[Plexus Mod Loader] Phase GAME_LAUNCH: net.minecraft.client.main.Main",
            "foreign mod(s) are initialised when Minecraft reaches its mod initialization point",
            "[Plexus Mod Loader] Initialising",
            "[fabric_mixin] client createTitle @Inject ran",
            "joined the game",
        )
    }
}

// MinecraftForge on the client (ADR-0021 G7; opens a window, run it alone after the headless checks): Forge's client
// launch handler with the Forge test mods, and fabric-client-session, a Fabric mod that plays 200 ticks in the world
// worldCreateSaveTest saved and then saves and quits, so Forge and Fabric mods also run together on the client.
clientWorldReload("forgeClient") {
    description = "Opens the saved world in a MinecraftForge client with Forge test mods and a Fabric mod (opens a window)."
    classpath.from(forgeClassPath)
    systemProperties.add("fabric_client_session.titleScreenshot=true")
    devModJars.from(modJars(":test-mods:forge-hello", ":test-mods:forge-at", ":test-mods:forge-mixin", ":test-mods:fabric-client-session"))
    worldName.set("plexus_forge_client")
    runDirectory.set(layout.buildDirectory.dir("plexus/forge-client-$minecraft"))
    timeoutSeconds.set(300)
    expectedOutput.addAll(
        "[Plexus Mod Loader] MinecraftForge 26.2-65.1.10 loads 3 Forge mod(s) itself on Plexus Mod Loader's game class loader",
        "Forge mod loading, version 65.1.10",
        // Plexus Mod Loader's early loading window in place of Forge's (ForgeEarlyWindowOff), closed when the game's shows.
        "[Plexus Mod Loader] Early loading window opened",
        "Early loading window: disabled net.minecraftforge.earlydisplay providing net.minecraftforge.fml.loading.ImmediateWindowProvider",
        "ImmediateWindowProvider fmlearlywindow, disabling",
        "[Plexus Mod Loader] Early loading window closed",
        "[forge_hello] Common setup: item forge_hello:hello_item is registered",
        "[forge_at] Mth.SIN has 65536 entries",
        "joined the game",
        "[forge_mixin] tickServer @Inject ran",
        "[fabric_client_session] 200 client ticks in the world; save and quit",
        "[fabric_client_session] left the saved world; stopping the client",
        // fabric-client-session returns to the title screen before it stops the client. Forge's patch draws its
        // branding instead of the vanilla version text; Plexus Mod Loader's lines go above Forge's (ForgeTitleBranding).
        "[Plexus Mod Loader] Loaded mods per loader: 0 Plexus, 1 Fabric, 0 Quilt, 3 Forge",
        "[Plexus Mod Loader] MinecraftForge 26.2-65.1.10 patched the target of Plexus Mod Loader's optional rule plexus:client_title_mod_counts; that rule is off",
        "[Plexus Mod Loader] Title screen: 2 line(s) of mod counts drawn above MinecraftForge's branding: Fabric mods: 1 | Forge mods: 3",
    )
}

// A Fabric mod and a Forge mod together on the client, as a player reported (2026-10-23): Sodium with its Fabric API
// modules and Physics Mod. Forge patches LevelExtractor.extractVisibleBlockEntities to take a Frustum, where Sodium
// injects with the vanilla parameters; without the bridge (HostPatchAdjustments) Mixin rejected that handler and took
// Fabric API's mixins on the same class with it, and the first frame failed with a ClassCastException
// (LevelRendererExtensions). Opens a window; run it alone after the headless checks.
if (minecraft == "26.2" || minecraft == "26.3") {
    clientWorldReload("forgeSodiumClient") {
        description = "Opens the saved world in a MinecraftForge client with Sodium (Fabric) and Physics Mod (Forge) (opens a window)."
        dependsOn(modCorpus)
        classpath.from(forgeClassPath)
        devModJars.from(modJars(":test-mods:fabric-client-session"))
        devModJars.from(corpusRoot.map { it.dir("fabric").asFileTree.matching { include("sodium-fabric-*.jar") } })
        devModJars.from(corpusRoot.map { it.dir("forge").asFileTree.matching { include("physics-mod-*.jar") } })
        worldName.set("plexus_forge_sodium")
        runDirectory.set(layout.buildDirectory.dir("plexus/forge-sodium-client-$minecraft"))
        timeoutSeconds.set(400)
        expectedOutput.addAll(
            "LevelExtractorMixin",
            "the injection runs with the patched parameters",
            if (minecraft == "26.2") "Forge mod loading, version 65.1.10" else "Forge mod loading, version 66.1.13",
            "joined the game",
            "[fabric_client_session] 200 client ticks in the world; save and quit",
            "[fabric_client_session] left the saved world; stopping the client",
        )
        unexpectedOutput.addAll(
            "are NOT loaded, because Plexus Mod Loader cannot run them as written",
            "PLEXUS-COMPAT-225",
        )
    }
}

// Physics Mod (Forge) breaking a block and a zombie in front of the player, alone and with Sodium (Fabric), with
// screenshots in <run>/screenshots/physics-*.png to look at (a player reported no debris or entity pieces with
// Sodium, 2026-10-23). fabric-client-session's physics probe does the breaking. Open a window; run them alone.
if (minecraft == "26.2") {
    for ((name, withSodium) in listOf("physicsProbeClient" to false, "physicsProbeSodiumClient" to true)) {
        clientWorldReload(name) {
            description = "Physics Mod breaks a block and a zombie on a MinecraftForge client" +
                (if (withSodium) " with Sodium" else "") + "; saves screenshots (opens a window)."
            dependsOn(modCorpus)
            classpath.from(forgeClassPath)
            devModJars.from(modJars(":test-mods:fabric-client-session"))
            devModJars.from(corpusRoot.map { it.dir("forge").asFileTree.matching { include("physics-mod-*.jar") } })
            if (withSodium) {
                devModJars.from(corpusRoot.map { it.dir("fabric").asFileTree.matching { include("sodium-fabric-*.jar") } })
            }
            systemProperties.add("fabric_client_session.physicsProbe=true")
            worldName.set(if (withSodium) "plexus_physics_sodium" else "plexus_physics")
            runDirectory.set(layout.buildDirectory.dir("plexus/$name-$minecraft"))
            timeoutSeconds.set(400)
            expectedOutput.addAll(
                "Forge mod loading, version 65.1.10",
                "[fabric_client_session] physics probe: stone and a zombie at",
                "[fabric_client_session] physics probe: block broken and zombie killed",
                "[fabric_client_session] screenshot physics-after-30.png",
                "[fabric_client_session] left the saved world; stopping the client",
            )
        }
    }
}

// Fabric API for Fabric mods when the mods folder has none (ADR-0046): Jade and AppleSkin need Fabric API, which is not
// among the mods; Plexus Mod Loader downloads its pinned build into the game directory's .plexus/fabric-api/ (the run
// folder is new each time, so every run downloads it) and loads it with them. Development launches leave it off unless
// -Dplexus.fabricApi=on. Network needed, headless.
if (!minecraft.startsWith("1.")) {
    scenarios.gameTest(
        "fabricApiProvisionGameTest",
        files(corpusRoot.map {
            it.dir("fabric").asFileTree.matching { include("Jade-*-Fabric-*.jar", "appleskin-fabric-*.jar") }
        }) + modJars(gameTestHarness),
    ) {
        dependsOn(modCorpus)
        description = "Fabric mods that need Fabric API, without it: Plexus Mod Loader downloads and adds its pinned Fabric API."
        systemProperty("plexus.fabricApi", "on")
        expectedOutput.addAll(
            "[Plexus Mod Loader] PLEXUS-DISCOVERY-004 Downloading Fabric API ",
            "[Plexus Mod Loader] PLEXUS-DISCOVERY-004 Fabric API ",
            "Fabric mod jade ",
            "Fabric mod appleskin ",
            "Fabric mod fabric-api ",
            worldsSavedLine,
        )
        unexpectedOutput.addAll("PLEXUS-DISCOVERY-008", "requires fabric-api")
    }
}

// The real Forge mods of the corpus on a MinecraftForge client (ADR-0021 G7; opens a window, run it alone after the
// headless checks), with fabric-client-session to play 200 ticks in the saved world and quit.
clientWorldReload("corpusForgeClient") {
    description = "Opens the saved world in a MinecraftForge client with every Forge mod of the real-mod corpus (opens a window)."
    dependsOn(modCorpus)
    modCorpusForge?.let { dependsOn(it) }
    classpath.from(forgeClassPath)
    devModJars.from(modJars(clientSession("fabric")))
    // Crash Assistant starts its own crash-report program on the client, which outlives the game and keeps the run
    // folder open.
    devModJars.from(corpusRoot.map {
        it.dir("forge").asFileTree.matching { include("*.jar"); exclude("CrashAssistant-*.jar"); exclude(brokenUnderForge) }
    })
    worldName.set("plexus_forge_corpus")
    runDirectory.set(layout.buildDirectory.dir("plexus/corpus-forge-client-$minecraft"))
    timeoutSeconds.set(400)
    expectedOutput.addAll(
        // The pinned Forge release of this Minecraft version (forge-releases.properties).
        "MinecraftForge $minecraft-",
        "Forge mod loading, version ",
        "joined the game",
    )
    expectedOutput.addAll(clientSessionLines("fabric"))
}

// NeoForge on the client (ADR-0026, N7; opens a window, run it alone after the headless checks): FML's client startup with
// The website's pictures (site/static/img/screens) and the home page's pre-launch example (LaunchCheck.js): one mods
// folder with mods of all four loaders on a MinecraftForge 26.3 client. Sodium, Fabric API and Architectury (Fabric),
// Freecam (Quilt), Forgeshot (Forge; no Fabric build, from compat/site-screenshots-26.3.json, so the corpus's counts stay
// as they are) and Jade (NeoForge): Architectury does not fit Forge's patch (224) and NeoForge does not run next to
// Forge (221). Saves the early window (.plexus/) and title.png with the mod counts and the notice of mods not loaded.
// Opens a 1600x900 window; run it alone after the headless checks.
if (minecraft == "26.3") {
    val siteScreenshotMods = layout.buildDirectory.dir("plexus/site-screenshot-mods")
    val modSiteScreenshots = tasks.register<dev.plexusmodloader.devtools.gradle.minecraft.ModCorpusTask>("modSiteScreenshots") {
        group = "verification"
        description = "Downloads the mods listed in compat/site-screenshots-26.3.json."
        lockFile = layout.projectDirectory.file("compat/site-screenshots-26.3.json")
        outputDirectory = siteScreenshotMods
        gameVersion = minecraft
        loaders = listOf("forge")
        refresh = false
        topPerLoader = 0
    }
    clientWorldReload("siteScreenshotsClient") {
        description = "Runs Fabric, Quilt, Forge and NeoForge mods in one MinecraftForge client and saves the website's screenshots (opens a window)."
        dependsOn(modCorpus, modCorpusQuilt, modSiteScreenshots)
        classpath.from(forgeClassPath)
        systemProperties.addAll("plexus.earlyWindow.snapshots=.plexus", "fabric_client_session.titleScreenshot=true")
        devModJars.from(modJars(":test-mods:fabric-client-session"))
        devModJars.from(corpusRoot.map {
            it.dir("fabric").asFileTree.matching { include("sodium-fabric-*.jar", "fabric-api-*.jar", "architectury-fabric-*.jar") }
        })
        devModJars.from(corpusRoot.map { it.dir("quilt").asFileTree.matching { include("Easy-freecam-*.jar") } })
        devModJars.from(siteScreenshotMods.map { it.dir("forge").asFileTree.matching { include("*.jar") } })
        devModJars.from(corpusRoot.map { it.dir("neoforge").asFileTree.matching { include("Jade-*-NeoForge-*.jar") } })
        // GUI scale 2 at 1600x900: the title screen's mod counts stay clear of its buttons.
        gameArguments.addAll("--width", "1600", "--height", "900")
        gameOptions.add("guiScale:2")
        worldName.set("plexus_site_screenshots")
        runDirectory.set(layout.buildDirectory.dir("plexus/site-screenshots-client-$minecraft"))
        timeoutSeconds.set(500)
        expectedOutput.addAll(
            "Forge mod loading, version 66.1.13",
            "PLEXUS-COMPAT-221",
            "PLEXUS-COMPAT-224",
            "joined the game",
            "[fabric_client_session] 200 client ticks in the world; save and quit",
            "[fabric_client_session] screenshot title.png",
            "[fabric_client_session] closing Plexus Mod Loader's notice of mods not loaded",
            "[fabric_client_session] screenshot title-counts.png",
            "[fabric_client_session] left the saved world; stopping the client",
        )
        unexpectedOutput.add("PLEXUS-COMPAT-225")
    }
}

// Plexus Mod Loader's early window in place of its own, the NeoForge test mod, a Plexus Mod, and neoforge-client-session, a NeoForge mod that plays 200 ticks in
// the world worldCreateSaveTest saved, then saves, quits to the title screen and stops the client.
if (minecraft == "26.2") {
    clientWorldReload("neoForgeClient") {
        description = "Opens the saved world in a NeoForge client with the NeoForge test mod and a Plexus Mod (opens a window)."
        javaAgents.from(plexusAgentJar)
        devModJars.from(modJars(":test-mods:neoforge-hello", ":test-mods:neoforge-client-session", native, nativeLib))
        worldName.set("plexus_neoforge_client")
        runDirectory.set(layout.buildDirectory.dir("plexus/neoforge-client-$minecraft"))
        timeoutSeconds.set(300)
        expectedOutput.addAll(
            // Plexus Mod Loader's early loading window; FML opens none (headless start).
            "[Plexus Mod Loader] Early loading window opened",
            "Not loading early display in headless mode",
            "[Plexus Mod Loader] Early loading window closed",
            "[Plexus Mod Loader] NeoForge 26.2.0.95 loads 2 NeoForge mod file(s) itself on Plexus Mod Loader's game class loader",
            "[Plexus Mod Loader] Loaded mods per loader: 2 Plexus, 0 Fabric, 0 Quilt, 0 Forge, 2 NeoForge",
            "[neoforge_hello] Constructed by FML in module neoforge_hello (neoforge_hello)",
            "[neoforge_hello] Common setup: item neoforge_hello:hello_item is registered",
            "[neoforge_hello] Plexus Mod native_lib: isLoaded = true",
            "[minimal_native_mod] Client entrypoint called",
            "joined the game",
            "[neoforge_client_session] 200 client ticks in the world; save and quit",
            "[neoforge_client_session] left the saved world; stopping the client",
            // NeoForge's patch draws its branding instead of the vanilla version text; Plexus Mod Loader's lines go above
            // NeoForge's (NeoForgeTitleBranding).
            "patched the target of Plexus Mod Loader's optional rule plexus:client_title_mod_counts; that rule is off",
            "[Plexus Mod Loader] Title screen: 2 line(s) of mod counts drawn above NeoForge's branding: Plexus mods: 2 | NeoForge mods: 2",
        )
    }
    // Forge on NeoForge, F-N2 and F-N3 in the client (ADR-0051): with -Dplexus.forgeOnNeoForge=on, NeoForge's FML constructs
    // the Forge mods forge-on-neoforge-hello, forge-on-neoforge-events and forge-on-neoforge-environment (Forge's side on
    // the client) with Forge's own FMLModContainer and passes
    // FMLCommonSetupEvent, FMLClientSetupEvent and the game events on (the client level's ticks on the client side, the
    // integrated server's on the server side), then the NeoForge mod neoforge-client-session plays 200 ticks in the saved
    // world, saves, quits and stops the client.
    clientWorldReload("forgeOnNeoForgeClient") {
        description = "Opens the saved world in a NeoForge client with Forge mods that run on NeoForge and get Forge's lifecycle and game events (Forge on NeoForge, F-N2 and F-N3; opens a window)."
        javaAgents.from(plexusAgentJar)
        devModJars.from(modJars(
            ":test-mods:neoforge-client-session",
            ":test-mods:forge-on-neoforge-hello",
            ":test-mods:forge-on-neoforge-events",
            ":test-mods:forge-on-neoforge-environment",
            ":test-mods:forge-on-neoforge-key-mapping",
            ":test-mods:forge-on-neoforge-event-subscriber",
            ":test-mods:forge-on-neoforge-config",
            ":test-mods:forge-on-neoforge-network",
            ":test-mods:forge-on-neoforge-input",
            ":test-mods:neoforge-input-driver",
            ":test-mods:forge-on-neoforge-late-construction",
        ))
        systemProperties.add("plexus.forgeOnNeoForge=on")
        worldName.set("plexus_forge_on_neoforge_client")
        runDirectory.set(layout.buildDirectory.dir("plexus/forge-on-neoforge-client-$minecraft"))
        timeoutSeconds.set(300)
        // ADR-0051 54: the late mod's saved key. The task writes options.txt anew on each run, so the saved key is put
        // there before launch; Minecraft's constructor saves the options before the late mod exists, which drops the
        // line, and the host must still give the mapping this key.
        // Without a version line Minecraft reads the file as data version 0 and runs every options fixer, and the LWJGL 3
        // key fixer fails on a key name (NumberFormatException, 26.2 window run 2026-12-05). A version above the game's is
        // meant to leave the lines as they are; not yet seen in a window run.
        gameOptions.add("version:100000")
        gameOptions.add("key_key.forge_on_neoforge_late_construction.probe:key.keyboard.k")
        expectedOutput.addAll(
            "[Plexus Mod Loader] Forge on NeoForge: ",
            "[forge_on_neoforge_hello] constructed in module forge_on_neoforge_hello",
            "[forge_on_neoforge_hello] FMLCommonSetupEvent received",
            "[forge_on_neoforge_events] FMLConstructModEvent received",
            "[forge_on_neoforge_events] FMLClientSetupEvent received",
            "[forge_on_neoforge_events] FMLLoadCompleteEvent received",
            "[forge_on_neoforge_events] ServerStartingEvent received",
            "[forge_on_neoforge_events] EntityJoinLevelEvent: tagged entity joined false, untagged entity joined true",
            "[forge_on_neoforge_events] LevelTickEvent.Pre on SERVER received",
            "[forge_on_neoforge_events] LevelTickEvent.Pre on CLIENT received",
            "[forge_on_neoforge_events] ServerTickEvent.Pre received",
            "Forge on NeoForge: 29 NeoForge game event(s) passed on to Forge mods (experimental, F-N3)",
            "[forge_on_neoforge_events] ClientPlayerNetworkEvent.LoggingIn (player present true) received",
            "[forge_on_neoforge_events] ClientTickEvent.Pre received",
            "[forge_on_neoforge_events] ClientTickEvent.Post received",
            "[forge_on_neoforge_events] RenderTickEvent.Pre received",
            "[forge_on_neoforge_events] RenderTickEvent.Post received",
            "[forge_on_neoforge_events] PlayerLoggedInEvent for ",
            "[forge_on_neoforge_events] PlayerTickEvent.Pre on SERVER received",
            "[forge_on_neoforge_events] PlayerTickEvent.Pre on CLIENT received",
            "[forge_on_neoforge_events] reload listener applied: prepared received",
            "Forge on NeoForge: NeoForge's key mapping registration passed on to Forge mods (experimental, F-N3)",
            "[forge_on_neoforge_key_mapping] RegisterKeyMappingsEvent received",
            "[forge_on_neoforge_key_mapping] key mapping in the game's options: true",
            // ADR-0051 54: a Forge mod whose constructor reads Minecraft is constructed in Minecraft's constructor, where
            // MinecraftForge constructs its mods, and registers a block, its item, a creative tab and a key mapping there.
            "[Plexus Mod Loader] Forge on NeoForge: forge-on-neoforge-late-construction",
            "Forge on NeoForge: forge_on_neoforge_late_construction is constructed in Minecraft's constructor",
            "[forge_on_neoforge_late_construction] constructed; Minecraft present: true, pack repository present: true",
            "[forge_on_neoforge_late_construction] FMLConstructModEvent received",
            "Forge on NeoForge: creative tabs sorted again after Forge mods constructed late added 1 (ADR-0051 54)",
            "[forge_on_neoforge_late_construction] RegisterKeyMappingsEvent received",
            "Forge on NeoForge: 1 key mapping(s) of Forge mods constructed late added, 1 with a saved key (ADR-0051 54)",
            "Forge on NeoForge: 1 Forge mod(s) constructed in Minecraft's constructor (forge_on_neoforge_late_construction; ADR-0051 54)",
            "[forge_on_neoforge_late_construction] block registered: true, block item registered: true, block placed: true, block state id: true",
            "[forge_on_neoforge_late_construction] key mapping in the game's options 1 time(s); key key.keyboard.k",
            "[forge_on_neoforge_late_construction] creative tab among the sorted tabs: true, search tabs: 1",
            // ADR-0051 49: a Forge client reload listener runs in the game's first resource reload, and a Forge client
            // command reaches the game's commands and runs with Forge's client command source.
            "Forge on NeoForge: NeoForge's client reload listener event passed on to Forge mods (experimental, F-N3)",
            "[forge_on_neoforge_key_mapping] RegisterClientReloadListenersEvent received",
            "Forge on NeoForge: 1 Forge client reload listener(s) added to NeoForge's client reload",
            "[forge_on_neoforge_key_mapping] client reload listener applied: prepared",
            "net.minecraftforge.client.event.RegisterClientCommandsEvent is passed on with its 2-argument constructor",
            "[forge_on_neoforge_key_mapping] RegisterClientCommandsEvent received",
            "[forge_on_neoforge_key_mapping] client command in the game's commands: true",
            "[forge_on_neoforge_key_mapping] client command ran for ",
            // ADR-0051 29: NeoForge's screen and input events, posted by the NeoForge driver once in the world, reach
            // the Forge mod's listeners with their values, and the Forge listener's cancel comes back to NeoForge's.
            "[forge_on_neoforge_input] constructed",
            "[forge_on_neoforge_input] ScreenEvent.MouseScrolled.Post at 1.0,2.0 by 3.0",
            "[forge_on_neoforge_input] ScreenEvent.KeyPressed.Pre for key 65",
            "[forge_on_neoforge_input] InputEvent.MouseButton.Pre for button 1, action 1",
            "[forge_on_neoforge_input] ScreenEvent.Closing for input driver screen",
            "[neoforge_input_driver] key 65 press cancelled by the Forge listener: true, key 66 press cancelled: false",
            // ADR-0051 31: the results the Forge listeners set (ALLOW on a press, DENY on a release) come back.
            "[forge_on_neoforge_input] ScreenEvent.MouseButtonPressed.Post for button 2, handled false",
            "[forge_on_neoforge_input] ScreenEvent.MouseButtonReleased.Post for button 2, handled true",
            "[neoforge_input_driver] unhandled press handled after the Forge listener: true, handled release handled after it: false",
            // ADR-0051 52: a Forge GUI layer added in Forge's overlay event is drawn by NeoForge's HUD, and NeoForge's
            // name tag events give one Forge event per entity (two for the scored one, one for the plain one).
            "Forge on NeoForge: Forge's GUI overlay layers passed on to NeoForge's GUI layers (experimental, ADR-0051 52)",
            "[forge_on_neoforge_key_mapping] AddGuiOverlayLayersEvent received",
            "Forge on NeoForge: 1 Forge GUI layer(s) added to NeoForge's GUI layers",
            "[forge_on_neoforge_key_mapping] GUI layer forge_on_neoforge_key_mapping:test_layer drawn",
            "Forge on NeoForge: NeoForge's name tag event passed on to Forge mods (experimental, ADR-0051 52)",
            "[forge_on_neoforge_key_mapping] RenderNameTagEvent 1 for Driver Name",
            "[forge_on_neoforge_key_mapping] RenderNameTagEvent 2 for Driver Plain",
            "[neoforge_input_driver] name tag events posted for 2 entities",
            "[forge_on_neoforge_event_subscriber] client only subscriber got ServerStartedEvent",
            "[forge_on_neoforge_event_subscriber] mod bus subscriber got FMLCommonSetupEvent",
            // F-N6: Forge's config tracker on a client (CLIENT and COMMON configs, then the integrated server's SERVER
            // config) and a Forge mod's config screen in NeoForge's mod list.
            "Forge on NeoForge: Forge's config tracker loaded 1 COMMON and 1 CLIENT config(s) of Forge mods (experimental, F-N6)",
            "[forge_on_neoforge_config] CLIENT config loaded from forge_on_neoforge_config-client.toml: scale 1.5",
            "[forge_on_neoforge_config] NeoForge's mod list gets the config screen: Forge on NeoForge Config settings",
            "[forge_on_neoforge_config] server started: SERVER config in the world's serverconfig folder true, file exists true",
            // F-N6 networking: the client's ping and the server's three answers over NeoForge's payloads (in memory).
            "Forge on NeoForge: 3 Forge channel(s) carried as NeoForge payloads ",
            // The SimpleChannel and, since ADR-0051 32, the test mod's event channel.
            "Forge on NeoForge: client handlers for 2 Forge channel(s) (ADR-0051 22)",
            "[forge_on_neoforge_network] client logged in; sending ping 1 to the server",
            "[forge_on_neoforge_network] server got ping 1 on the server thread: true, from a player: true, server side: true",
            "[forge_on_neoforge_network] client got pong 2, client side: true",
            "[forge_on_neoforge_network] client got pong 101, client side: true",
            "[forge_on_neoforge_network] client got pong 1001, client side: true",
            "[forge_on_neoforge_network] client work for pong 2 ran on the client thread: true",
            "joined the game",
            "[neoforge_client_session] 200 client ticks in the world; save and quit",
            "[neoforge_client_session] left the saved world; stopping the client",
            // Forge's side as the host sets it for the client (forge-on-neoforge-environment).
            "[forge_on_neoforge_environment] Bootstrap.bootStrap: FMLEnvironment.dist = CLIENT",
            "[forge_on_neoforge_environment] constructed: FMLEnvironment.dist = CLIENT, FMLLoader.getDist() = CLIENT, isDedicatedServer() = false",
            "[forge_on_neoforge_environment] FMLLoader.getGamePath() is FMLPaths.GAMEDIR: true",
        )
        unexpectedOutput.addAll(
            "PLEXUS-COMPAT-229",
            "FMLDedicatedServerSetupEvent received",
            "[forge_on_neoforge_event_subscriber] server only subscriber",
            "NeoForge's mod list gets no config screen",
            "was not handled",
            "client command failed",
            "client reload listener event is not passed on",
        )
    }
}

// Headless check of the client's Mixins with the corpus's NeoForge mods (no window): NeoForge's FML starts for the client
// without its early window (-Dplexus.neoforge.mixinAudit=true), and instead of the game Plexus Mod Loader loads every class
// the mods' Mixin configurations target, through FML's class loader, and reports each that fails. Mod construction and
// rendering are not checked here (corpusNeoForgeClient opens the window for that).
scenarios.gameTest(
    "corpusNeoForgeClientMixins",
    files(corpusRoot.map {
        it.dir("neoforge").asFileTree.matching {
            include("*.jar"); exclude(brokenUnderNeoForge); exclude(brokenOnNeoForgeClient)
        }
    }) + modJars(":test-mods:neoforge-client-session"),
) {
    dependsOn(modCorpus, "prepareMinecraftClient")
    description = "Loads the client classes the corpus's NeoForge mods' Mixins target, through NeoForge on the client, without a window."
    runsNeoForge()
    systemProperty("plexus.neoforge.mixinAudit", "true")
    launchSpecFile.set(tasks.named<dev.plexusmodloader.devtools.gradle.minecraft.PrepareMinecraftTask>("prepareMinecraftClient")
        .flatMap { it.launchSpecFile })
    launchTarget.set("client")
    gameArgumentOverrides.set(listOf<String>())
    // Plexus Mod Loader's rule for the title screen's mod counts targets NeoForge's BrandingControl, in NeoForge's
    // universal jar; it must be planned there, not left off.
    unexpectedOutput.add("optional rule plexus:client_title_mod_counts_neoforge; that rule is off")
    unexpectedOutput.add("Mixin audit failure:")
    expectedOutput.set(listOf(
        "NeoForge mod file(s) itself on Plexus Mod Loader's game class loader",
        "Not loading early display in headless mode.",
        "Mixin audit: ",
        " Mixin configuration(s) loaded through FML's class loader, 0 failed",
    ))
}

// ADR-0051 54, headless: a client launch with Forge on NeoForge and a Forge mod whose constructor reads Minecraft, run
// up to FML's start without a window (-Dplexus.neoforge.mixinAudit=true). The pre-launch steps run as on a client: the
// link check passes the mod, the patched Minecraft has the call the late path needs, and the mod is held back. FML then
// stops before Minecraft exists, so the late construction itself is not run (forgeOnNeoForgeClient on 26.2 opens the
// window for that).
if (minecraft.startsWith("26.")) {
    scenarios.gameTest(
        "forgeOnNeoForgeLateConstructionCheck",
        modJars(":test-mods:neoforge-client-session", ":test-mods:forge-on-neoforge-late-construction"),
    ) {
        dependsOn("prepareMinecraftClient")
        description = "Checks before launch that a NeoForge client holds a Forge mod that reads Minecraft at construction back, without a window (ADR-0051 54)."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        systemProperty("plexus.neoforge.mixinAudit", "true")
        launchSpecFile.set(tasks.named<dev.plexusmodloader.devtools.gradle.minecraft.PrepareMinecraftTask>("prepareMinecraftClient")
            .flatMap { it.launchSpecFile })
        launchTarget.set("client")
        gameArgumentOverrides.set(listOf<String>())
        // Both rules on Minecraft's constructor must be planned: without an order the engine rejects both.
        unexpectedOutput.addAll(
            "PLEXUS-COMPAT-229",
            "ADR-0051 53",
            "rule=plexus:forge_on_neoforge_late_construction",
            "rule=plexus:mod_initialization_client",
            "Mixin audit failure:",
        )
        expectedOutput.set(listOf(
            "[Plexus Mod Loader] Forge on NeoForge: forge-on-neoforge-late-construction",
            "is constructed in Minecraft's constructor, where MinecraftForge constructs its mods: its construction reads the client's Minecraft (ForgeOnNeoForgeLateConstruction.<init> calls Minecraft.getInstance()) (ADR-0051 54)",
            "Not loading early display in headless mode.",
            "Mixin audit: ",
            " Mixin configuration(s) loaded through FML's class loader, 0 failed",
        ))
    }

    // ADR-0051 54, both sides: forge-on-neoforge-late-sync reads Minecraft at construction on a client only, behind a
    // check of Forge's side. On a server it is constructed at FML's stage like any Forge mod, and logs the numeric IDs of
    // its block, block state and item there.
    scenarios.gameTest(
        "forgeOnNeoForgeLateSyncServer",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-late-sync"),
    ) {
        description = "Constructs the both-sides late test mod on the game test server at FML's stage and logs its block and item IDs (ADR-0051 54)."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        expectedOutput.addAll(
            "[forge_on_neoforge_late_sync] constructed on DEDICATED_SERVER",
            "[forge_on_neoforge_late_sync] server ids: block ",
            "[forge_on_neoforge_late_sync] every block state ID is below the state count: true",
            "All 1 required tests passed",
            worldsSavedLine,
        )
        unexpectedOutput.addAll(
            "PLEXUS-COMPAT-229",
            "is constructed in Minecraft's constructor",
            "client half constructed",
        )
    }

    // The client side of the same mod in a client window: the client holds it back and constructs it in Minecraft's
    // constructor; its block and item are registered there, and in the saved world the integrated server places the block
    // and gives the item, which the client then finds. The mod adds no creative tab, so the tab sort of ADR-0051 54 does
    // not run.
    val lateSyncClientLines = listOf(
        "Forge on NeoForge: forge_on_neoforge_late_sync is constructed in Minecraft's constructor",
        "[forge_on_neoforge_late_sync] constructed on CLIENT",
        "[forge_on_neoforge_late_sync] client half constructed; Minecraft present: true",
        "Forge on NeoForge: 1 Forge mod(s) constructed in Minecraft's constructor (forge_on_neoforge_late_sync; ADR-0051 54)",
        "[forge_on_neoforge_late_sync] client ids before joining: block ",
        "[forge_on_neoforge_late_sync] client ids in the world: block ",
        "[forge_on_neoforge_late_sync] client sees the server's block: forge_on_neoforge_late_sync:sync_block",
        "[forge_on_neoforge_late_sync] client has the server's item: forge_on_neoforge_late_sync:sync_block",
        "[neoforge_client_session] 200 client ticks in the world; save and quit",
        "[neoforge_client_session] left the saved world; stopping the client",
    )
    clientWorldReload("forgeOnNeoForgeLateSyncClient") {
        description = "Opens the saved world in a NeoForge client with a Forge mod constructed late that registers a block and an item, and finds them in the world and the inventory (ADR-0051 54; opens a window)."
        javaAgents.from(plexusAgentJar)
        devModJars.from(modJars(":test-mods:neoforge-client-session", ":test-mods:forge-on-neoforge-late-sync"))
        systemProperties.add("plexus.forgeOnNeoForge=on")
        worldName.set("plexus_forge_on_neoforge_late_sync")
        runDirectory.set(layout.buildDirectory.dir("plexus/forge-on-neoforge-late-sync-client-$minecraft"))
        timeoutSeconds.set(300)
        expectedOutput.addAll(lateSyncClientLines)
        expectedOutput.addAll(
            "[forge_on_neoforge_late_sync] server ids: block ",
            // The integrated server shares the client's block state ID map, which the late registration baked a second
            // time (IDs twice the dedicated server's before NeoForgeRegistryOpening applied the frozen snapshot again).
            "[forge_on_neoforge_late_sync] every block state ID is below the state count: true",
            "[forge_on_neoforge_late_sync] player logged in: block placed 3 blocks above them: true, block item given: true",
        )
        unexpectedOutput.addAll("PLEXUS-COMPAT-229", "creative tabs sorted again")
    }

    // The two-process check of ADR-0051 54: a dedicated server constructs the mod at FML's stage, a client constructs it
    // late and joins the server. The client must find the block the server placed and the item it gave, which arrive as
    // numeric IDs, and its IDs in the world must be the server's. The dedicated server needs the EULA accepted by the user
    // in the server folder (Plexus Mod Loader does not accept it); the task keeps that file. Opens a window.
    tasks.register<dev.plexusmodloader.devtools.gradle.minecraft.ClientJoinServerTask>("forgeOnNeoForgeLateSyncJoin") {
        group = "verification"
        description = "Starts a dedicated server and a client that joins it, with a Forge mod the client constructs late, and checks that both agree on its block and item IDs (ADR-0051 54; needs eula.txt from the user; opens a window)."
        val reload = tasks.named<dev.plexusmodloader.devtools.gradle.minecraft.ClientWorldReloadTask>("clientWorldReloadTest")
        dependsOn("prepareMinecraftClient", "prepareMinecraftServer")
        classpath.from(Callable { reload.get().classpath })
        javaLauncher.set(reload.flatMap { it.javaLauncher })
        transformCacheDirectory.set(reload.flatMap { it.transformCacheDirectory })
        clientLaunchSpecFile.set(reload.flatMap { it.launchSpecFile })
        serverLaunchSpecFile.set(tasks.named<dev.plexusmodloader.devtools.gradle.minecraft.PrepareMinecraftTask>("prepareMinecraftServer")
            .flatMap { it.launchSpecFile })
        javaAgents.from(plexusAgentJar)
        devModJars.from(modJars(":test-mods:neoforge-client-session", ":test-mods:forge-on-neoforge-late-sync"))
        systemProperties.add("plexus.forgeOnNeoForge=on")
        // A folder outside the scenario folders, which other tasks clear: it keeps the user's eula.txt.
        serverRunDirectory.set(layout.buildDirectory.dir("plexus/late-sync-join-server-$minecraft"))
        clientRunDirectory.set(layout.buildDirectory.dir("plexus/late-sync-join-client-$minecraft"))
        port.set(25599)
        timeoutSeconds.set(420)
        expectedServerOutput.addAll(
            "[forge_on_neoforge_late_sync] constructed on DEDICATED_SERVER",
            "[forge_on_neoforge_late_sync] server ids: block ",
            "[forge_on_neoforge_late_sync] every block state ID is below the state count: true",
            "[forge_on_neoforge_late_sync] player logged in: block placed 3 blocks above them: true, block item given: true",
        )
        expectedClientOutput.addAll(lateSyncClientLines)
        unexpectedOutput.addAll("PLEXUS-COMPAT-229", "creative tabs sorted again")
        sameOnBothSides.put(
            "[forge_on_neoforge_late_sync] server ids:", "[forge_on_neoforge_late_sync] client ids in the world:")
    }

    // ADR-0051 71 and 74: the game itself posts the events and sends the messages. neoforge-window-driver opens the
    // inventory, crafts, hovers an item, chats and opens the advancements screen; forge-on-neoforge-screens logs Forge's
    // events, draws from them and marks the chat messages; forge-on-neoforge-network sends a payload channel message to
    // the server and back. With -PwindowForgeMods=<folder> the Forge mods of that folder join in.
    val windowForgeMods = providers.gradleProperty("windowForgeMods").map { fileTree(it) { include("*.jar") } }
    val windowScriptMods = modJars(
        ":test-mods:neoforge-client-session",
        ":test-mods:neoforge-window-driver",
        ":test-mods:forge-on-neoforge-screens",
        ":test-mods:forge-on-neoforge-network",
    )
    val windowScriptLines = listOf(
        "[forge_on_neoforge_screens] ScreenEvent.Render.Pre for InventoryScreen",
        "[forge_on_neoforge_screens] ScreenEvent.Render.Post for InventoryScreen",
        "[forge_on_neoforge_screens] ContainerScreenEvent.Render.Background for InventoryScreen",
        "[forge_on_neoforge_screens] ContainerScreenEvent.Render.Foreground for InventoryScreen",
        "minecraft:oak_planks on the client side",
        "[forge_on_neoforge_screens] ClientChatEvent: hello from the window driver",
        "hello from the window driver +forge-sent",
        "[forge_on_neoforge_screens] SystemMessageReceivedEvent: system message from the window driver",
        "[forge_on_neoforge_screens] work queued in load complete ran on the render thread",
        "[forge_on_neoforge_screens] reload listener registered in load complete",
        "[neoforge_window_driver] script played",
        "[neoforge_client_session] left the saved world; stopping the client",
    )
    clientWorldReload("forgeOnNeoForgeScreensClient") {
        description = "Plays a script in a NeoForge client window (inventory, crafting, tooltip, chat, advancements) with a Forge mod that listens to Forge's screen, chat and crafting events, with screenshots (ADR-0051 74; opens a window)."
        javaAgents.from(plexusAgentJar)
        devModJars.from(windowScriptMods)
        windowForgeMods.orNull?.let { devModJars.from(it) }
        systemProperties.addAll("plexus.forgeOnNeoForge=on", "neoforge_client_session.ticks=400")
        worldName.set("plexus_forge_on_neoforge_screens")
        runDirectory.set(layout.buildDirectory.dir("plexus/forge-on-neoforge-screens-client-$minecraft"))
        timeoutSeconds.set(400)
        gameOptions.add("pauseOnLostFocus:false")
        expectedOutput.addAll(windowScriptLines)
        expectedOutput.addAll(
            "minecraft:oak_planks on the server side",
            "client got a parcel of 3 minecraft:diamond after 2 hop(s)",
        )
    }
    // The same script over a TCP connection: one client opens the saved world to LAN and a second one joins it, so every
    // payload is written and read by its codec, which a single player world's memory connection skips. No dedicated server
    // runs, so no eula.txt is needed. Opens two windows.
    tasks.register<dev.plexusmodloader.devtools.gradle.minecraft.ClientJoinServerTask>("forgeOnNeoForgeLanJoin") {
        group = "verification"
        description = "Opens a saved world to LAN in one NeoForge client and joins it with a second, with Forge mods that send payloads and listen to chat, screen and crafting events on both (ADR-0051 71 and 74; opens two windows)."
        val reload = tasks.named<dev.plexusmodloader.devtools.gradle.minecraft.ClientWorldReloadTask>("clientWorldReloadTest")
        dependsOn("worldCreateSaveTest", "prepareMinecraftClient")
        classpath.from(Callable { reload.get().classpath })
        javaLauncher.set(reload.flatMap { it.javaLauncher })
        transformCacheDirectory.set(reload.flatMap { it.transformCacheDirectory })
        clientLaunchSpecFile.set(reload.flatMap { it.launchSpecFile })
        serverLaunchSpecFile.set(reload.flatMap { it.launchSpecFile })
        hostWorld.set(reload.flatMap { it.sourceWorld })
        hostReadyLine.set("[neoforge_window_driver] the world is open to LAN: true")
        javaAgents.from(plexusAgentJar)
        devModJars.from(windowScriptMods)
        windowForgeMods.orNull?.let { devModJars.from(it) }
        port.set(25598)
        systemProperties.add("plexus.forgeOnNeoForge=on")
        // The host stays in its world until the task ends it.
        serverSystemProperties.addAll("neoforge_window_driver.lanPort=25598", "neoforge_client_session.ticks=100000")
        clientSystemProperties.add("neoforge_client_session.ticks=400")
        serverRunDirectory.set(layout.buildDirectory.dir("plexus/forge-on-neoforge-lan-host-$minecraft"))
        clientRunDirectory.set(layout.buildDirectory.dir("plexus/forge-on-neoforge-lan-join-$minecraft"))
        timeoutSeconds.set(600)
        expectedServerOutput.addAll(
            "PlexusJoiner joined the game",
            "server got a parcel of 3 minecraft:diamond after 1 hop(s), over a memory connection: false",
            "the server got the chat message 'hello from the window driver +forge-sent' from PlexusJoiner",
            "minecraft:oak_planks on the server side",
        )
        expectedClientOutput.addAll(windowScriptLines)
        expectedClientOutput.addAll(
            "client got pong 2, client side: true",
            "client got a parcel of 3 minecraft:diamond after 2 hop(s), over a memory connection: false",
        )
    }

    val corpusForgeModsForClientCheck = files(corpusRoot.map {
        it.dir("forge").asFileTree.matching {
            include("*.jar"); exclude(brokenUnderForge)
            (findProperty("forgeOnNeoForgeClientLeaveOut") as String?)
                ?.split(",")?.filter { it.isNotBlank() }?.forEach { exclude(it.trim()) }
        }
    })
    // ADR-0051 54, headless: the Forge jars of corpusForgeOnNeoForgeClient in a client launch run up to FML's start
    // without a window, as forgeOnNeoForgeLateConstructionCheck. The diagnosis line of every Forge jar and the jars
    // held back for the late path are logged as in the window task, so the client's pre-launch table can be compared
    // with an earlier window run before a window opens. Neither construction nor the late path runs here.
    scenarios.gameTest(
        "corpusForgeOnNeoForgeClientCheck",
        modJars(clientSession("neoforge")) + corpusForgeModsForClientCheck,
    ) {
        dependsOn(modCorpus, "prepareMinecraftClient")
        description = "Checks the corpus's Forge mods before launch in a NeoForge client with -Dplexus.forgeOnNeoForge=on and the diagnosis on, without a window (ADR-0051 54)."
        runsNeoForge()
        systemProperty("plexus.forgeOnNeoForge", "on")
        systemProperty("plexus.forgeOnNeoForge.diagnose", "all")
        systemProperty("plexus.neoforge.mixinAudit", "true")
        launchSpecFile.set(tasks.named<dev.plexusmodloader.devtools.gradle.minecraft.PrepareMinecraftTask>("prepareMinecraftClient")
            .flatMap { it.launchSpecFile })
        launchTarget.set("client")
        gameArgumentOverrides.set(listOf<String>())
        forgeModsThatRun.from(corpusForgeModsForClientCheck)
        forgeModsLeftOut.set(forgeModsLeftOutBesideNeoForge)
        // Decision 53's reason would mean the host found no place for the late path and left the mods out instead.
        unexpectedOutput.addAll(
            "ADR-0051 53",
            "rule=plexus:forge_on_neoforge_late_construction",
            "rule=plexus:mod_initialization_client",
            "Mixin audit failure:",
        )
        expectedOutput.set(listOf(
            "Forge on NeoForge: NeoForge's FML runs ",
            "Forge on NeoForge diagnosis: ",
            // Simple Voice Chat on every 26.x version.
            "is constructed in Minecraft's constructor, where MinecraftForge constructs its mods",
            "Not loading early display in headless mode.",
            "Mixin audit: ",
            " Mixin configuration(s) loaded through FML's class loader, 0 failed",
        ))
    }
}

// The client classes that the corpus's Fabric and NeoForge mods' Mixins target, loaded through NeoForge on the client
// with one Mixin serving both (ADR-0026 30), without a window: the headless check of the client side of
// corpusFabricNeoForge. A Fabric mixin that NeoForge's patch stops is reported (138) and does not fail a class.
scenarios.gameTest(
    "corpusFabricNeoForgeClientMixins",
    files(corpusRoot.map {
        it.dir("fabric").asFileTree.matching { include("*.jar"); exclude(brokenUnderNeoForge); exclude(brokenOnNeoForgeClient) }
    }) + files(corpusRoot.map {
        it.dir("neoforge").asFileTree.matching {
            include("*.jar"); exclude(brokenUnderNeoForge); exclude(brokenOnNeoForgeClient)
        }
    }),
) {
    dependsOn(modCorpus, "prepareMinecraftClient")
    description = "Loads the client classes the corpus's Fabric and NeoForge mods' Mixins target, through NeoForge on the client, without a window."
    runsNeoForge()
    systemProperty("plexus.neoforge.mixinAudit", "true")
    launchSpecFile.set(tasks.named<dev.plexusmodloader.devtools.gradle.minecraft.PrepareMinecraftTask>("prepareMinecraftClient")
        .flatMap { it.launchSpecFile })
    launchTarget.set("client")
    gameArgumentOverrides.set(listOf<String>())
    unexpectedOutput.add("Mixin audit failure:")
    expectedOutput.set(listOf(
        "Fabric or Quilt mod(s) run together; one Mixin serves both (ADR-0026 30)",
        "Not loading early display in headless mode.",
        // One build of Cloth Config: NeoForge's (ADR-0026 37).
        "loads its own build of it as cloth_config (the same ID as NeoForge spells it)",
        "Mixin audit: ",
        " Mixin configuration(s) loaded through FML's class loader, 0 failed",
    ))
    // Fabric API's client rendering modules run as Plexus Mod Loader's builds on NeoForge's hooks (ADR-0031): the
    // originals' mixins do not fit NeoForge's patch (its GUI layers, picture-in-picture renderers, block model
    // extensions), and Indigo, which renders every block of the level, would miss NeoForge's block extensions.
    if (minecraft == "26.2" || minecraft == "26.3") {
        expectedOutput.addAll(
            "does not fit the host's patch (PLEXUS-COMPAT-224); Plexus Mod Loader runs its build on the host's hooks instead (ADR-0031): fabric-rendering-v1-",
            "does not fit the host's patch (PLEXUS-COMPAT-224); Plexus Mod Loader runs its build on the host's hooks instead (ADR-0031): fabric-renderer-api-v1-",
            "does not fit the host's patch (PLEXUS-COMPAT-224); Plexus Mod Loader runs its build on the host's hooks instead (ADR-0031): fabric-model-loading-api-v1-",
            "loads next to the host but does not work there as it does under Fabric Loader; Plexus Mod Loader runs its build on the host's hooks instead (ADR-0031): fabric-renderer-indigo-",
        )
    }
}

// The corpus's Fabric and NeoForge mods on a NeoForge client up to right before Minecraft.<init> creates the game window
// (ADR-0026 38): FML starts without its early window (plexus.neoforge.headless), NeoForge loads its mods,
// Fabric mods initialise, and Fabric API's afterModInit freezes the built-in registries a second time after NeoForge;
// fabric-client-bootstrap-probe then stops the client. The headless check of corpusFabricNeoForgeClient's start.
scenarios.gameTest(
    "corpusFabricNeoForgeClientBootstrap",
    files(corpusRoot.map {
        it.dir("fabric").asFileTree.matching { include("*.jar"); exclude(brokenUnderNeoForge); exclude(brokenOnNeoForgeClient) }
    }) + files(corpusRoot.map {
        it.dir("neoforge").asFileTree.matching {
            include("*.jar"); exclude(brokenUnderNeoForge); exclude(brokenOnNeoForgeClient)
        }
    }) + modJars(":test-mods:fabric-client-bootstrap-probe"),
) {
    dependsOn(modCorpus, "prepareMinecraftClient")
    description = "Starts a NeoForge client with the corpus's Fabric and NeoForge mods up to right before the game window, after mod initialization (needs a display)."
    // No window opens, but Minecraft.<init> initialises GLFW (SDL on 26.3) before the point where the probe stops it.
    needsDisplay()
    runsNeoForge()
    systemProperty("plexus.neoforge.headless", "true")
    systemProperty("fabric_client_bootstrap_probe.stop", "true")
    launchSpecFile.set(tasks.named<dev.plexusmodloader.devtools.gradle.minecraft.PrepareMinecraftTask>("prepareMinecraftClient")
        .flatMap { it.launchSpecFile })
    launchTarget.set("client")
    gameArgumentOverrides.set(listOf<String>())
    expectedOutput.set(listOf(
        "Fabric or Quilt mod(s) run together; one Mixin serves both (ADR-0026 30)",
        "Not loading early display in headless mode.",
        "[fabric_client_bootstrap_probe] Minecraft.<init> reached the game window after mod initialization; registries frozen: root = true, item = true, block = true",
    ))
    unexpectedOutput.addAll("Registry is already frozen", "PLEXUS-COMPAT-110")
}

// The real NeoForge mods of the corpus on a NeoForge client (ADR-0026, N7; opens a window, run it alone after the headless
// checks), with neoforge-client-session to play 200 ticks in the saved world and quit. The client-only mods that stop a
// NeoForge server (Sodium, Iris, ImmediatelyFast, Zoomify, ...) run here.
clientWorldReload("corpusNeoForgeClient") {
    description = "Opens the saved world in a NeoForge client with every NeoForge mod of the real-mod corpus (opens a window)."
    dependsOn(modCorpus)
    modCorpusNeoForge?.let { dependsOn(it) }
    javaAgents.from(plexusAgentJar)
    devModJars.from(modJars(clientSession("neoforge")))
    if (!plexusDrivesClient) {
        devModJars.from(modJars(":test-mods:neoforge-environment-probe"))
    }
    devModJars.from(corpusRoot.map {
        it.dir("neoforge").asFileTree.matching {
            include("*.jar"); exclude(brokenUnderNeoForge); exclude(brokenOnNeoForgeClient)
        }
    })
    worldName.set("plexus_neoforge_corpus")
    runDirectory.set(layout.buildDirectory.dir("plexus/corpus-neoforge-client-$minecraft"))
    timeoutSeconds.set(400)
    expectedOutput.addAll(
        "NeoForge mod file(s) itself on Plexus Mod Loader's game class loader",
        // NeoForge 20.4 and 21.1 (FML 2 and 4 on ModLauncher) report their game layer instead, as corpusNeoForgeServer.
        if (neoForgeOnModLauncher) "[Plexus Mod Loader] FML's game layer:" else "[Plexus Mod Loader] FML ",
        "joined the game",
    )
    expectedOutput.addAll(clientSessionLines("neoforge"))
    if (!plexusDrivesClient) {
        expectedOutput.addAll(
            "[neoforge_environment_probe] Fabric Loader API visible: false, Quilt Loader API visible: false",
            "line(s) of mod counts drawn above NeoForge's branding",
        )
    }
    if (lambDynamicLightsOnNeoForgeClient && !plexusDrivesClient) {
        expectedOutput.add("for lambdynlights finds lambdynlights.toml: true")
    }
}

// Forge on NeoForge in a client (ADR-0051 27, F-N8; opens a window, run it alone after the headless checks): every
// Forge mod of the corpus on NeoForge's client with -Dplexus.forgeOnNeoForge=on and the diagnosis on, so that each
// Forge mod's client-side reasons are logged and those that fit are constructed in a real client; neoforge-client-session
// plays 200 ticks in the saved world and quits. Its first run (26.2, 2026-11-25) logged the diagnosis of 35 Forge jars
// and then stopped at JourneyMap's Fabric stub, which stops the game on purpose as under Fabric Loader (as in
// notOnGameTestServer). Since ADR-0051 46 JourneyMap, a jar for Fabric and Forge, is offered to Forge's mod container and,
// when left out, is not run by the Fabric bridge either, so the task keeps it. The client baseline of F-N9 (2026-11-26)
// runs the task on every 26.x version next to corpusForgeClient.
clientWorldReload("corpusForgeOnNeoForgeClient") {
    description = "Forge on NeoForge (F-N8): opens the saved world in a NeoForge client with every Forge mod of the corpus, with -Dplexus.forgeOnNeoForge=on and the diagnosis of ADR-0051 27 (opens a window)."
    dependsOn(modCorpus)
    javaAgents.from(plexusAgentJar)
    devModJars.from(modJars(clientSession("neoforge")))
    val corpusForgeModsForWindow = files(corpusRoot.map {
        it.dir("forge").asFileTree.matching {
            include("*.jar"); exclude(brokenUnderForge)
            // CWB is a multi-loader jar NeoForge runs as a NeoForge mod. corpusForgeOnNeoForge leaves it out only
            // because its config reaches the client class Window on the game test server; a client has that class.
            // A measurement run can leave out more jars, one that stops the client among them, so that the others
            // are measured (-PforgeOnNeoForgeClientLeaveOut=a-*.jar,b.jar).
            (findProperty("forgeOnNeoForgeClientLeaveOut") as String?)
                ?.split(",")?.filter { it.isNotBlank() }?.forEach { exclude(it.trim()) }
        }
    })
    devModJars.from(corpusForgeModsForWindow)
    systemProperties.add("plexus.forgeOnNeoForge=on")
    systemProperties.add("plexus.forgeOnNeoForge.diagnose=all")
    forgeModsThatRun.from(corpusForgeModsForWindow)
    forgeModsLeftOut.set(forgeModsLeftOutBesideNeoForge)
    worldName.set("plexus_forge_on_neoforge_corpus")
    runDirectory.set(layout.buildDirectory.dir("plexus/corpus-forge-on-neoforge-client-$minecraft"))
    timeoutSeconds.set(400)
    expectedOutput.addAll(
        "Forge on NeoForge: NeoForge's FML runs ",
        "Forge on NeoForge diagnosis: ",
        "joined the game",
    )
    expectedOutput.addAll(clientSessionLines("neoforge"))
}

// The corpus's Fabric and NeoForge mods in one NeoForge client (ADR-0026 30; opens a window, run it alone after the
// headless checks, corpusFabricNeoForgeClientMixins first): one Mixin serves both, neoforge-client-session plays 200
// ticks in the saved world and quits.
clientWorldReload("corpusFabricNeoForgeClient") {
    description = "Opens the saved world in a NeoForge client with every Fabric and NeoForge mod of the real-mod corpus (opens a window)."
    dependsOn(modCorpus)
    modCorpusNeoForge?.let { dependsOn(it) }
    javaAgents.from(plexusAgentJar)
    // 1.20.4 and 1.21.1 (NeoForge 20.4 and 21.1 on ModLauncher, ADR-0043 point 10): Plexus Mod Loader's client session.
    devModJars.from(modJars(clientSession("neoforge")))
    devModJars.from(corpusRoot.map {
        it.dir("fabric").asFileTree.matching { include("*.jar"); exclude(brokenUnderNeoForge); exclude(brokenOnNeoForgeClient) }
    })
    devModJars.from(corpusRoot.map {
        it.dir("neoforge").asFileTree.matching {
            include("*.jar"); exclude(brokenUnderNeoForge); exclude(brokenOnNeoForgeClient)
        }
    })
    worldName.set("plexus_fabric_neoforge_corpus")
    runDirectory.set(layout.buildDirectory.dir("plexus/corpus-fabric-neoforge-client-$minecraft"))
    timeoutSeconds.set(500)
    expectedOutput.addAll(
        "Fabric or Quilt mod(s) run together; one Mixin serves both (ADR-0026 30)",
        "share Fabric's Mixin",
        "joined the game",
    )
    expectedOutput.addAll(clientSessionLines("neoforge"))
    if (neoForgeOnModLauncher) {
        expectedOutput.add("for the Mixin Fabric mods share; FML's own Mixin does not start (ADR-0043)")
        if (minecraft == "1.21.1") {
            expectedOutput.add("Other loaders' mods initialise after NeoForge's registration on this client (ClientModLoader.begin, ADR-0043)")
        }
    } else {
        // One build of Cloth Config, NeoForge's: with both, its example config was registered twice and the client
        // stopped (ADR-0026 37).
        expectedOutput.add("loads its own build of it as cloth_config (the same ID as NeoForge spells it)")
    }
}

// The same client on 1.21.1 without the NeoForge corpus's Forgified Fabric API, so the Fabric corpus's Fabric API (its own
// build) runs next to NeoForge 21.1.265, as when a player adds Fabric mods and Fabric API to NeoForge. Its networking
// registers minecraft:register and minecraft:unregister with its codec; NeoForge's MinecraftUnregisterPayload met it
// (ClassCastException to Fabric API's RegistrationPayload) and the integrated server dropped the connection (2026-11-12,
// 2026-11-14) until the NeoForge 21.1 host wrote NeoForge's own payloads with NeoForge's codec and left Fabric API's to
// it (plexus:custom_payload_encoding, NeoForgeForeignPayloads, ADR-0026 40). Client mod initialization stays at
// Minecraft's point here (Fabric API's own key binding API).
if (minecraft == "1.21.1") {
    clientWorldReload("corpusFabricApiNeoForgeClient") {
        description = "Opens the saved world in a NeoForge 21.1 client with the real-mod corpus's Fabric mods and Fabric API's own build next to its NeoForge mods (opens a window)."
        dependsOn(modCorpus)
        modCorpusNeoForge?.let { dependsOn(it) }
        javaAgents.from(plexusAgentJar)
        devModJars.from(modJars(clientSession("neoforge")))
        devModJars.from(corpusRoot.map {
            it.dir("fabric").asFileTree.matching { include("*.jar"); exclude(brokenUnderNeoForge); exclude(brokenOnNeoForgeClient) }
        })
        devModJars.from(corpusRoot.map {
            it.dir("neoforge").asFileTree.matching {
                include("*.jar"); exclude(brokenUnderNeoForge); exclude(brokenOnNeoForgeClient)
                exclude("forgified-fabric-api-*.jar")
            }
        })
        worldName.set("plexus_fabric_neoforge_corpus")
        runDirectory.set(layout.buildDirectory.dir("plexus/corpus-fabric-api-neoforge-client-$minecraft"))
        timeoutSeconds.set(500)
        expectedOutput.addAll(
            "Fabric or Quilt mod(s) run together; one Mixin serves both (ADR-0026 30)",
            "for the Mixin Fabric mods share; FML's own Mixin does not start (ADR-0043)",
            "Transformed net/neoforged/neoforge/network/registration/NetworkRegistry with [plexus:neoforge_send_check_clientbound",
            "with [plexus:custom_payload_encoding]",
            "joined the game",
        )
        expectedOutput.addAll(clientSessionLines("neoforge"))
        unexpectedOutput.addAll(
            "Failed to encode packet",
            "Other loaders' mods initialise after NeoForge's registration on this client",
        )
    }
}

// The corpus's Quilt and NeoForge mods in one NeoForge client on 1.20.4 and 1.21.1 (NeoForge 20.4 and 21.1 on
// ModLauncher; opens a window, run it alone after the headless checks): the jars of corpusQuiltNeoForge, QSL left out as there (leavesQslOut),
// without the jars brokenOnQuiltClient, brokenOnNeoForgeClient and brokenOnQuiltNeoForgeClient list; Plexus Mod
// Loader's client session plays 200 ticks in the saved world and quits.
// Locki 0.12.0 depends on quilt_loader only, but its DefaultInventoryNodes implements QSL's ModInitializer; its Gui mixin
// loads that class when the hotbar is drawn, so without QSL the client stops with NoClassDefFoundError
// (corpusQuiltNeoForgeClient 1.20.4, 2026-11-12). The same class load fails under Quilt Loader without QSL, which was not
// run.
// On 1.21.1 (NeoForge 21.1.265), since 2026-11-13: the NeoForge corpus's Forgified Fabric API stands in for Fabric API,
// Plexus Mod Loader makes the Fabric and Quilt mods' packs (ForeignModPacks; before, JourneyMap's core shader
// journeymap:shaders/core/sepia_3.json was not found and the client stayed on the title screen), and their initialization
// runs after NeoForge's mod loading in Minecraft's constructor, without the game thread as at Minecraft's point
// (NeoForgeFml4ClientModInitialization, ModInitializationPoint; before, Ren's Timber 1.0.0 stopped the client in
// Architectury's KeyMappingRegistryImpl, which reads NeoForge's ModList, with NullPointerException).
// XDLib 3.1.0 (a NeoForge and Quilt jar) is left out on 1.21.1: its DownloadingTerrainScreenMixin and ProgressScreenMixin
// merge ReceivingLevelScreen.render and ProgressScreen.render, so FancyMenu's @WrapWithCondition there cannot inject
// ("cannot inject into ... merged by dev.xdpxi.xdlib.mixin.client.DownloadingTerrainScreenMixin"), its controller field
// stays null and the client stops when it joins the world (ReceivingLevelScreen.init, NullPointerException, 2026-11-13).
// Two mods' mixins, not Plexus Mod Loader's; the pair was not run on another loader.
val brokenOnQuiltNeoForgeClient = listOf("locki-0.12.0-standalone.jar") +
    listOf("xdlib-3.1.0-neo+quilt.jar").filter { minecraft == "1.21.1" }
if (minecraft == "1.20.4" || minecraft == "1.21.1") {
    clientWorldReload("corpusQuiltNeoForgeClient") {
        description = "Opens the saved world in a NeoForge client with every Quilt and NeoForge mod of the real-mod corpus (opens a window)."
        dependsOn(modCorpus, modCorpusQuilt)
        modCorpusNeoForge?.let { dependsOn(it) }
        javaAgents.from(plexusAgentJar)
        devModJars.from(modJars(clientSession("neoforge")))
        devModJars.from(
            quiltCorpus(gameTestServer = true, besideHost = true, client = true)
                .filter {
                    it.name !in quiltBrokenUnderNeoForge && it.name !in brokenOnQuiltClient &&
                        it.name !in brokenOnQuiltNeoForgeClient
                },
        )
        devModJars.from(corpusRoot.map {
            it.dir("neoforge").asFileTree.matching {
                include("*.jar"); exclude(brokenUnderNeoForge); exclude(brokenOnNeoForgeClient)
            }
        })
        worldName.set("plexus_quilt_neoforge_corpus")
        runDirectory.set(layout.buildDirectory.dir("plexus/corpus-quilt-neoforge-client-$minecraft"))
        timeoutSeconds.set(500)
        expectedOutput.addAll(
            "Fabric or Quilt mod(s) run together; one Mixin serves both (ADR-0026 30)",
            "share Fabric's Mixin",
            "for the Mixin Fabric mods share; FML's own Mixin does not start (ADR-0043)",
            "joined the game",
        )
        expectedOutput.addAll(clientSessionLines("neoforge"))
        if (minecraft == "1.21.1") {
            // NeoForge 21.1 makes FML's ModList in Minecraft's constructor, after its mod initialization point
            // (NeoForgeFml4ClientModInitialization, ADR-0043).
            expectedOutput.add("Other loaders' mods initialise after NeoForge's registration on this client (ClientModLoader.begin, ADR-0043)")
        }
    }
}

// What a player sees of their mods on NeoForge (opens a window, run it alone after the headless checks): Sodium and Iris
// carry Fabric API modules and libraries inside them, FancyMenu does not run next to NeoForge's title screen, and a
// NeoForge mod lacks a required mod. The early window (snapshot early-window.png), the game's loading screen and the
// title screen show the installed mods with the bundled ones in brackets, and the mods that are not loaded.
if (minecraft == "26.2" || minecraft == "26.3") {
    clientWorldReload("neoForgeModCountClient") {
        description = "Shows the mod counts and the mods not loaded on the early window, loading screen and title screen of a NeoForge client (opens a window)."
        dependsOn(modCorpus)
        javaAgents.from(plexusAgentJar)
        systemProperties.addAll("plexus.earlyWindow.snapshots=.plexus", "neoforge_client_session.titleScreenshot=true")
        devModJars.from(modJars(":test-mods:neoforge-client-session", ":test-mods:neoforge-unmet"))
        devModJars.from(corpusRoot.map {
            it.dir("fabric").asFileTree.matching {
                include("sodium-fabric-*.jar", "iris-fabric-*.jar", "fancymenu_fabric_*.jar", "konkrete_fabric_*.jar", "melody_fabric_*.jar")
            }
        })
        worldName.set("plexus_neoforge_mod_counts")
        runDirectory.set(layout.buildDirectory.dir("plexus/neoforge-mod-count-client-$minecraft"))
        timeoutSeconds.set(400)
        expectedOutput.addAll(
            "[Plexus Mod Loader] Early loading window opened",
            "mod(s) in the mods folder are NOT loaded: ",
            "[Plexus Mod Loader] Loading screen marks: Mods: Fabric ",
            " included)",
            "neoforge_unmet - see logs/latest.log",
            "joined the game",
            "[neoforge_client_session] left the saved world; stopping the client",
            "line(s) of mod counts drawn above NeoForge's branding",
            " (see logs/latest.log)",
            // Back on the title screen the notice of mods not loaded stays until the player closes it (screenshots/title.png).
            "[Plexus Mod Loader] Notice of mods not loaded shown over the title screen: Some mods were not loaded | ",
            // Each installed mod that is not loaded by name, loader, code and a one-line reason (ADR-0060).
            "neoforge_unmet (NeoForge) - NeoForge left it out: a mod it needs is missing or has the wrong version | The reason for each mod is in logs/latest.log.",
            "[Plexus Mod Loader] Mod list button added to the title screen",
            "[neoforge_client_session] screenshot title.png",
            "[Plexus Mod Loader] Notice of mods not loaded closed by the player",
        )
    }
}

// Fabric API's client hooks in a client world with fabric-client-probe (opens a window, run it alone after the headless
// checks): an item tooltip line, screen init and extract events, an extended menu that the integrated server opens for
// the player with its opening data and screen, the water fluid render handler, a streamed sound's audio stream, and
// whether block breaking goes on when the held stack of a tool that allows it changes (a plain pickaxe does not).
// Alone (fabricClientProbe), next to NeoForge (neoForgeFabricClientProbe), where Plexus Mod Loader runs its builds of
// the item, menu, screen, sound and fluid rendering modules (ADR-0031), and next to MinecraftForge
// (forgeFabricClientProbe), where the original modules run through Mixin bridges; all print the same lines.
val fabricApiJar = corpusRoot.map { it.dir("fabric").asFileTree.matching { include("fabric-api-*.jar") } }
val clientProbeLines = listOf(
    "[fabric_client_probe] tooltip of minecraft:stick has the probe's line: true",
    "[fabric_client_probe] FluidRenderingRegistry has a handler for minecraft:water: true",
    "[fabric_client_probe] client made the extended menu with opening data 42 and opened its screen: true",
    "[fabric_client_probe] ScreenEvents.AFTER_INIT ran: true, afterExtract ran: true",
    "[fabric_client_probe] streamed sound asked FabricSoundInstance.getAudioStream: true",
    "[fabric_client_probe] breaking goes on when the held probe tool changes: true",
    "[fabric_client_probe] breaking goes on when a held wooden pickaxe changes: false",
)
clientWorldReload("fabricClientProbe") {
    description = "Checks Fabric API's client hooks in a client world with real Fabric API (opens a window)."
    dependsOn(modCorpus)
    devModJars.from(modJars(":test-mods:fabric-client-probe", ":test-mods:fabric-client-session"))
    devModJars.from(fabricApiJar)
    worldName.set("plexus_fabric_client_probe")
    runDirectory.set(layout.buildDirectory.dir("plexus/fabric-client-probe-$minecraft"))
    timeoutSeconds.set(300)
    expectedOutput.addAll(clientProbeLines)
    expectedOutput.addAll(
        "joined the game",
        "[fabric_client_session] 200 client ticks in the world; save and quit",
        "[fabric_client_session] left the saved world; stopping the client",
    )
}
clientWorldReload("neoForgeFabricClientProbe") {
    description = "Checks Fabric API's client hooks in a NeoForge client world with real Fabric API (opens a window)."
    dependsOn(modCorpus)
    javaAgents.from(plexusAgentJar)
    devModJars.from(modJars(":test-mods:fabric-client-probe", ":test-mods:neoforge-client-session"))
    devModJars.from(fabricApiJar)
    worldName.set("plexus_neoforge_fabric_client_probe")
    runDirectory.set(layout.buildDirectory.dir("plexus/neoforge-fabric-client-probe-$minecraft"))
    timeoutSeconds.set(400)
    expectedOutput.addAll(clientProbeLines)
    expectedOutput.addAll(
        "Fabric or Quilt mod(s) run together; one Mixin serves both (ADR-0026 30)",
        // The original screen and menu modules fit NeoForge's patch (PLEXUS-COMPAT-226): Gui's screen drawing wraps
        // NeoForge's ClientHooks.extractScreen, and openMenu's injections follow its body into NeoForge's overload.
        "PLEXUS-COMPAT-226 Fabric mod fabric-screen-api-v1 (fabric-screen-api-v1.mixins.json, GuiMixin): @WrapOperation onExtractGui",
        "runs its build on the host's hooks instead (ADR-0031): fabric-sound-api-v1-",
        "runs its build on the host's hooks instead (ADR-0031): fabric-rendering-fluids-v1-",
        "PLEXUS-COMPAT-226 Fabric mod fabric-menu-api-v1 (fabric-menu-api-v1.mixins.json, ServerPlayerMixin): @Inject fabric_storeOpenedMenu",
        "runs its build on the host's hooks instead (ADR-0031): fabric-item-api-v1-",
        "joined the game",
        "[neoforge_client_session] 200 client ticks in the world; save and quit",
        "[neoforge_client_session] left the saved world; stopping the client",
    )
}

clientWorldReload("forgeFabricClientProbe") {
    description = "Checks Fabric API's client hooks in a MinecraftForge client world with real Fabric API (opens a window)."
    dependsOn(modCorpus)
    classpath.from(forgeClassPath)
    systemProperties.add("plexus.forge=always")
    devModJars.from(modJars(":test-mods:fabric-client-probe", ":test-mods:fabric-client-session"))
    devModJars.from(fabricApiJar)
    worldName.set("plexus_forge_fabric_client_probe")
    runDirectory.set(layout.buildDirectory.dir("plexus/forge-fabric-client-probe-$minecraft"))
    timeoutSeconds.set(400)
    expectedOutput.addAll(clientProbeLines)
    expectedOutput.addAll(
        // Forge draws the screen through its own drawScreen and posts its screen input events around the vanilla calls;
        // Fabric's screen events run on those (HostTargetCalls, HostStaticCalls). Forge asks shouldCauseBlockBreakReset
        // where vanilla asks isSameItemSameComponents (the block break reset bridge).
        "PLEXUS-COMPAT-226 Fabric mod fabric-screen-api-v1 (fabric-screen-api-v1.mixins.json, GuiMixin): @WrapOperation onExtractGui",
        "joined the game",
        "[fabric_client_session] 200 client ticks in the world; save and quit",
        "[fabric_client_session] left the saved world; stopping the client",
    )
    unexpectedOutput.addAll(
        "are NOT loaded, because Plexus Mod Loader cannot run them as written",
        "PLEXUS-COMPAT-225",
    )
}

// The client side of a Fabric mod's own fluid (fabric-content-registries-v0's LocalPlayer and Hud mixins; opens a
// window, run it alone after the headless checks): the test mod puts the player, in survival mode and sprinting, at the
// bottom of its sludge pool and names what the client sees, with screenshots/fluid.png for the air bubbles. Alone, next
// to MinecraftForge (-Dplexus.forge=always, no Forge mod needed) and next to NeoForge, where the module runs as Plexus
// Mod Loader's build (ADR-0031). The same lines everywhere.
val fluidClientLines = listOf(
    "[fabric_custom_fluid] client probe: player put in the sludge pool",
    "[fabric_custom_fluid] client player eyes in sludge: true",
    "[fabric_custom_fluid] client player air below full: true",
    "[fabric_custom_fluid] client player swims in sludge while sprinting: true",
    "[fabric_custom_fluid] screenshot fluid.png",
)
clientWorldReload("fabricFluidClient") {
    description = "Puts the player in a Fabric mod's own fluid in a client world with real Fabric API (opens a window)."
    dependsOn(modCorpus)
    systemProperties.add("fabric_custom_fluid.clientProbe=true")
    devModJars.from(fabricFluidMod + modJars(":test-mods:fabric-client-session"))
    // All of Fabric API, as a player has it, here and next to the hosts: its networking and registry sync run too.
    devModJars.from(fabricApiJar)
    worldName.set("plexus_fabric_fluid_client")
    runDirectory.set(layout.buildDirectory.dir("plexus/fabric-fluid-client-$minecraft"))
    timeoutSeconds.set(400)
    expectedOutput.addAll(fluidClientLines)
    expectedOutput.add("[fabric_client_session] left the saved world; stopping the client")
}
clientWorldReload("forgeFluidClient") {
    description = "Puts the player in a Fabric mod's own fluid in a MinecraftForge client world with real Fabric API (opens a window)."
    dependsOn(modCorpus)
    classpath.from(forgeClassPath)
    systemProperties.addAll("fabric_custom_fluid.clientProbe=true", "plexus.forge=always")
    devModJars.from(fabricFluidMod + modJars(":test-mods:fabric-client-session"))
    devModJars.from(fabricApiJar)
    worldName.set("plexus_forge_fluid_client")
    runDirectory.set(layout.buildDirectory.dir("plexus/forge-fluid-client-$minecraft"))
    timeoutSeconds.set(400)
    expectedOutput.addAll(fluidClientLines)
    expectedOutput.addAll(
        "runs its build on the host's hooks instead (ADR-0031): fabric-content-registries-v0-",
        // Forge's fluid overlay check took the original's expression mixin's place: a crash at the first chunk before.
        "runs its build on the host's hooks instead (ADR-0031): fabric-rendering-fluids-v1-",
        // Forge's channel list on minecraft:register is written with Forge's codec: the join broke before.
        "joined the game",
        "[fabric_client_session] left the saved world; stopping the client",
    )
    // All of Fabric API loads next to Forge on the client: screen, object builder, renderer and data generation
    // modules through Mixin bridges, the hanging sign, particle and data generation injections that Forge does itself
    // taken out (PLEXUS-COMPAT-226).
    unexpectedOutput.addAll(
        "are NOT loaded, because Plexus Mod Loader cannot run them as written",
        "PLEXUS-COMPAT-225",
    )
}
clientWorldReload("neoForgeFluidClient") {
    description = "Puts the player in a Fabric mod's own fluid in a NeoForge client world with real Fabric API (opens a window)."
    dependsOn(modCorpus)
    javaAgents.from(plexusAgentJar)
    systemProperties.add("fabric_custom_fluid.clientProbe=true")
    devModJars.from(fabricFluidMod + modJars(":test-mods:neoforge-client-session"))
    devModJars.from(fabricApiJar)
    worldName.set("plexus_neoforge_fluid_client")
    runDirectory.set(layout.buildDirectory.dir("plexus/neoforge-fluid-client-$minecraft"))
    timeoutSeconds.set(400)
    expectedOutput.addAll(fluidClientLines)
    expectedOutput.addAll(
        "runs its build on the host's hooks instead (ADR-0031): fabric-content-registries-v0-",
        "[neoforge_client_session] left the saved world; stopping the client",
    )
}

// The same installation with Forge mods (ADR-0024; opens a window, run it alone after the headless checks): the
// profile's -javaagent puts Forge's file systems on the class path, and Forge's client runs Forge mods with
// fabric-client-session, which plays 200 ticks in the saved world and then saves and quits (as forgeClient does in
// development). On 26.2 the Forge mods are the Forge test mods, which are built against 26.2's Forge; on another
// version they are the real Forge mods of that version's corpus, as corpusForgeClient runs them (Forge full support B6).
launcherProfile("launcherProfileForgeTest", "plexus/launcher-profile-forge-$minecraft/minecraft") {
    description = "Installs Plexus Mod Loader with the installer jar and starts the profile like the Minecraft Launcher with Forge mods (opens a window)."
    modJars.from(modJars(clientSession("fabric")))
    worldName.set("plexus_profile_forge")
    expectedOutput.add("[Plexus Mod Loader] Added Forge's file systems to the JVM class path")
    if (minecraft == "26.2") {
        modJars.from(modJars(":test-mods:forge-hello", ":test-mods:forge-at", ":test-mods:forge-mixin"))
        timeoutSeconds.set(600)
        expectedOutput.addAll(
            "[Plexus Mod Loader] MinecraftForge 26.2-65.1.10 loads 3 Forge mod(s) itself on Plexus Mod Loader's game class loader",
            "Forge mod loading, version 65.1.10",
            "[forge_hello] Common setup: item forge_hello:hello_item is registered",
            "[forge_at] Mth.SIN has 65536 entries",
            "joined the game",
            "[forge_mixin] tickServer @Inject ran",
        )
    } else {
        dependsOn(modCorpus)
        // The jars corpusForgeClient runs (Crash Assistant's own program outlives the game and keeps the folder open).
        modJars.from(corpusRoot.map {
            it.dir("forge").asFileTree.matching { include("*.jar"); exclude("CrashAssistant-*.jar"); exclude(brokenUnderForge) }
        })
        timeoutSeconds.set(400)
        expectedOutput.addAll(
            // The pinned Forge release of this Minecraft version (forge-releases.properties).
            "MinecraftForge $minecraft-",
            "Forge mod loading, version ",
            "joined the game",
        )
    }
    expectedOutput.addAll(clientSessionLines("fabric"))
}

// The same installation with NeoForge mods (ADR-0026, N9; opens a window, run it alone after the headless checks): the
// profile's -javaagent opens java.lang.invoke to FML's modules, and NeoForge's client runs NeoForge mods with
// neoforge-client-session, which plays 200 ticks in the saved world and then saves and quits. On 26.2 the NeoForge mods
// are the NeoForge test mod; on another version they are the real NeoForge mods of that version's corpus, as
// corpusNeoForgeClient runs them.
launcherProfile("launcherProfileNeoForgeTest", "plexus/launcher-profile-neoforge-$minecraft/minecraft") {
    description = "Installs Plexus Mod Loader with the installer jar and starts the profile like the Minecraft Launcher with NeoForge mods (opens a window)."
    modJars.from(modJars(clientSession("neoforge")))
    worldName.set("plexus_profile_neoforge")
    if (minecraft == "26.2") {
        modJars.from(modJars(":test-mods:neoforge-hello"))
        timeoutSeconds.set(300)
        expectedOutput.addAll(
            "[Plexus Mod Loader] NeoForge 26.2.0.95 loads 2 NeoForge mod file(s) itself on Plexus Mod Loader's game class loader",
            "[neoforge_hello] Common setup: item neoforge_hello:hello_item is registered",
        )
    } else {
        dependsOn(modCorpus)
        modJars.from(corpusRoot.map {
            it.dir("neoforge").asFileTree.matching { include("*.jar"); exclude(brokenUnderNeoForge) }
        })
        timeoutSeconds.set(400)
        expectedOutput.add("NeoForge mod file(s) itself on Plexus Mod Loader's game class loader")
    }
    expectedOutput.addAll(
        "[Plexus Mod Loader] Phase GAME_LAUNCH: NeoForge ",
        "joined the game",
    )
    expectedOutput.addAll(clientSessionLines("neoforge"))
    // Without Forge mods nothing of Forge is downloaded (ADR-0024).
    absentPaths.add(".plexus/forge")
}

// The real-mod corpus on the client (opens a window, so it is not part of compatibilityCorpus; run it alone after the
// headless checks, AGENTS.md): every Fabric mod of the corpus plus fabric-mixin, in the world worldCreateSaveTest
// saved, up to joining it. Fabric's preLaunch, Mixin on client classes (Sodium, Iris, Lithium) and the client
// initialisation point in the Minecraft constructor all run here.
clientWorldReload("corpusFabricClient") {
    description = "Opens the saved world in the client with every Fabric mod of the real-mod corpus (opens a window)."
    dependsOn(modCorpus)
    // fabric-client-session plays 200 ticks in the world, then saves and quits as a player does.
    devModJars.from(modJars(":test-mods:fabric-mixin", ":test-mods:fabric-client-session"))
    devModJars.from(corpus("fabric"))
    // CustomSkinLoader's one jar for every loader sits in the corpus's forge folder; players put it in a Fabric
    // mods folder too, and it is the mod that needs Fabric Loader's launcher (FabricLauncherBase.addToClassPath).
    devModJars.from(corpusRoot.map { it.dir("forge").asFileTree.matching { include("CustomSkinLoader_Universal-*.jar") } })
    worldName.set("plexus_fabric_corpus")
    runDirectory.set(layout.buildDirectory.dir("plexus/corpus-fabric-client-$minecraft"))
    timeoutSeconds.set(300)
    expectedOutput.addAll(
        "[Plexus Mod Loader] Phase GAME_LAUNCH: net.minecraft.client.main.Main",
        corpusCounts("[Plexus Mod Loader] Foreign mods: 140 loaded, 37 not loaded"),
        corpusCounts("[Plexus Mod Loader] Initialising 140 foreign mod(s)", "[Plexus Mod Loader] Initialising "),
        // CustomSkinLoader adds its common jar with FabricLauncherBase and reads version.json through the system class
        // loader to pick the rules for this version.
        "(CustomSkinLoader Bootstrap) Added CustomSkinLoader Common jar to Fabric class path",
        "(CustomSkinLoader Bootstrap) Transformed Fabric target net.minecraft.client.resources.SkinManager with",
        "[fabric_mixin] client createTitle @Inject ran",
        "[fabric_mixin] getGameInstance() is this client: true",
        corpusCounts("(Iris) Shaders are disabled because no valid shaderpack is selected", "joined the game"),
        "joined the game",
        "[fabric_client_session] 200 client ticks in the world; save and quit",
        // Only when the integrated server stops (opening the world saves too).
        "(MinecraftServer) Stopping server",
        "(MinecraftServer) Saving worlds",
        "[fabric_client_session] left the saved world; stopping the client",
    )
}

// The Quilt corpus on the client (Quilt full support Q6; opens a window, so it is not part of compatibilityCorpus; run it
// alone after the headless checks, AGENTS.md): every jar of modCorpusQuilt plus quilt-hello, in the world
// worldCreateSaveTest saved; 200 ticks in the world, save and quit, then the client stops.
clientWorldReload("corpusQuiltClient") {
    description = "Opens the saved world in the client with every mod of the Quilt mod corpus (opens a window)."
    dependsOn(modCorpusQuilt)
    devModJars.from(modJars(clientSession("fabric"), ":test-mods:quilt-hello"))
    if (minecraft.startsWith("1.")) {
        // Before 26.1: the game test server run's jars, QSL kept or left out as there (leavesQslOut).
        devModJars.from(quiltCorpus(gameTestServer = true, client = true).filter { it.name !in brokenOnQuiltClient })
    } else {
        devModJars.from(corpusRoot.map {
            // The world this opens cannot load the data of quiltDataBrokenOnGame's mods either.
            it.dir("quilt").asFileTree.matching {
                include("*.jar"); exclude(brokenOnQuiltClient); exclude(quiltDataBrokenOnGame)
            }
        })
    }
    worldName.set("plexus_quilt_corpus")
    // One folder per Minecraft version, so each version's client log stays after the next version's run.
    runDirectory.set(layout.buildDirectory.dir("plexus/corpus-quilt-client/$minecraft"))
    timeoutSeconds.set(300)
    expectedOutput.addAll(
        "[Plexus Mod Loader] Phase GAME_LAUNCH: net.minecraft.client.main.Main",
        "[Plexus Mod Loader] Foreign mods: ",
        // quilt_hello's client side: Quilt Loader's API, the client entrypoint, and Quilt's stripping on the client.
        "[quilt_hello] client entrypoint ran",
        "[quilt_hello] MinecraftQuiltLoader.getEnvironmentType() = CLIENT, QuiltLoader.getRawGameVersion() = $minecraft",
        "[quilt_hello] stripped on CLIENT: @ClientOnly method present = true, @DedicatedServerOnly method present = false",
    )
    // Only when the integrated server stops (opening the world saves too). Before 26.1 the logger names differ by version
    // (Minecraft on 1.21.1, MinecraftServer on 1.21.11), and a corpus mod hides the join chat line on 1.21.11, so the
    // join is PlayerList's login line there.
    if (minecraft.startsWith("1.")) {
        expectedOutput.addAll(" logged in with entity id ", " Stopping server", " Saving worlds")
    } else {
        expectedOutput.addAll("joined the game", "(MinecraftServer) Stopping server", "(MinecraftServer) Saving worlds")
    }
    expectedOutput.addAll(clientSessionLines("fabric"))
}

// The same corpus assessed for client and server without starting the game (ModCorpusAssessmentTest).
dependencies {
    testImplementation(libs.gson)
    testImplementation(project(":plexus-bridge-api"))
}
tasks.register<Test>("corpusAssessment") {
    group = "verification"
    description = "Assesses the real-mod corpus for client and server: each mod alone and all together (no game)."
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform()
    filter { includeTestsMatching("*ModCorpusAssessmentTest") }
    // The Quilt corpus sits in the same folder (quilt/) and is assessed with the rest.
    dependsOn("prepareMinecraftClient", "prepareMinecraftServer", modCorpus)
    if (!minecraft.startsWith("1.") || quiltCorpusLock.exists()) {
        dependsOn(modCorpusQuilt)
    }
    val launchSpecs = layout.buildDirectory.dir("plexus/minecraft")
    systemProperty("plexus.corpus", corpusRoot.get().asFile.absolutePath)
    systemProperty("plexus.clientSpec", launchSpecs.get().file("$minecraft-client.json").asFile.absolutePath)
    systemProperty("plexus.serverSpec", launchSpecs.get().file("$minecraft-server.json").asFile.absolutePath)
    systemProperty("plexus.corpusReport", layout.buildDirectory.dir("reports/plexus").get().asFile.absolutePath)
    testLogging { showStandardStreams = true }
    outputs.upToDateWhen { false }
}
// The Quilt corpus alone, as a Quilt player installs it, for the client and the server (Quilt full support Q6, Q7): the
// verdicts on the client side without opening a window (build/reports/plexus/quilt/).
tasks.register<Test>("corpusAssessmentQuilt") {
    group = "verification"
    description = "Assesses the Quilt mod corpus alone for client and server: each mod alone and all together (no game)."
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform()
    filter { includeTestsMatching("*ModCorpusAssessmentTest") }
    dependsOn("prepareMinecraftClient", "prepareMinecraftServer", modCorpusQuilt)
    val launchSpecs = layout.buildDirectory.dir("plexus/minecraft")
    systemProperty("plexus.corpus", corpusRoot.get().dir("quilt").asFile.absolutePath)
    systemProperty("plexus.clientSpec", launchSpecs.get().file("$minecraft-client.json").asFile.absolutePath)
    systemProperty("plexus.serverSpec", launchSpecs.get().file("$minecraft-server.json").asFile.absolutePath)
    systemProperty("plexus.corpusReport", layout.buildDirectory.dir("reports/plexus/quilt").get().asFile.absolutePath)
    testLogging { showStandardStreams = true }
    outputs.upToDateWhen { false }
}

// Every mixin of the Quilt corpus applied to its targets without starting the game (Quilt full support Q6): the
// fabric-mixin-audit harness loads, without initialising, each class a Mixin configuration of that side targets and
// reports each one Mixin fails, then stops the JVM before the game's main class runs. The client variant therefore
// opens no window. Headless; a FAILED line fails the task.
listOf("client", "server").forEach { side ->
    val auditName = "mixinAuditQuilt" + side.replaceFirstChar(Char::uppercase)
    val auditMods = files(corpusRoot.map {
        it.dir("quilt").asFileTree.matching { include("*.jar"); if (side == "client") exclude(brokenOnQuiltClient) }
    })
    scenarios.gameTest(auditName, auditMods + modJars(":test-mods:fabric-mixin-audit")) {
        dependsOn(modCorpusQuilt)
        description = "Applies every $side mixin of the Quilt mod corpus to its targets, without starting the game."
        val prepare = if (side == "client") "prepareMinecraftClient" else "prepareMinecraftServer"
        launchSpecFile.set(tasks.named<dev.plexusmodloader.devtools.gradle.minecraft.PrepareMinecraftTask>(prepare)
            .flatMap { it.launchSpecFile })
        launchTarget.set(if (side == "client") "client" else "dedicated_server")
        // A second guard for the client: without the required --accessToken, Minecraft's client main stops at its
        // option parser, before any window, should the harness ever not stop the JVM first.
        gameArgumentOverrides.set(if (side == "client") listOf("--plexusMixinAuditOnly") else listOf<String>())
        systemProperty("plexus.mixinAudit", "true")
        expectedOutput.set(listOf("[plexus_mixin_audit] audited "))
        unexpectedOutput.set(listOf("[plexus_mixin_audit] FAILED", "[Plexus Mod Loader] Phase GAME_LAUNCH"))
    }
}

tasks.register("compatibilityCorpus") {
    group = "verification"
    description = "Real mods from Modrinth: no-game assessment for both sides and game test server runs (network)."
    if (minecraft.startsWith("1.")) {
        dependsOn("corpusAssessment", "corpusFabric", "corpusFabricServer")
        // Fabric mods next to MinecraftForge (ADR-0021 G8) where a Forge release is pinned (1.20.x since ADR-0047).
        if (hasForgeRelease) {
            dependsOn("corpusFabricForge")
        }
        // corpusQuilt runs on 1.20.1 too since remapper revision 5 (2026-11-08): Cardinal Components API 5.2.3's
        // implicit @ModifyVariable in BlockInput.place found no local when every frame was made full (revision 4).
        if (quiltCorpusLock.exists()) {
            dependsOn("corpusQuiltServer", "corpusQuilt")
        }
    } else {
        dependsOn(
            corpusScenarios, quiltCorpusScenarios, fabricApiEvents, "corpusAssessment", "corpusNeoForgeClientMixins",
            "corpusFabricNeoForgeClientMixins", "corpusFabricNeoForgeClientBootstrap",
            "mixinAuditQuiltClient", "mixinAuditQuiltServer", "forgeOnNeoForgeChunky", "forgeOnNeoForgeNoChatReports",
            "forgeOnNeoForgeDungeonsAndTaverns", "corpusForgeOnNeoForge", "corpusForgeOnNeoForgeClientCheck",
        )
        if (minecraft == "26.2" || minecraft == "26.3") {
            dependsOn("fabricApiHostCheck")
        }
        // Said again at the end, where a run of the whole corpus is read: a skipped scenario is not a passed one.
        dev.plexusmodloader.devtools.gradle.minecraft.GameDisplay.missing().ifPresent { reason ->
            doLast {
                logger.warn("compatibilityCorpus: corpusFabricNeoForgeClientBootstrap was SKIPPED, not verified: $reason")
            }
        }
    }
}

tasks.register("compatibilityMatrix") {
    group = "verification"
    description = "Runs every mixed-loader and regression scenario on the game test server."
    dependsOn(matrix)
    if (minecraft == "1.21.11") {
        dependsOn("neoForgePlexusReloadListeners")
    }
    dependsOn("nativeShowcaseOnForge")
    // Forge on NeoForge (ADR-0051, experimental): the scenarios above on every 26.x version, and on 26.2 the ones whose
    // test mods are built for 26.2 only. Before 2.3.0 they ran only by hand at release.
    if (minecraft.startsWith("26.")) {
        dependsOn(
            "forgeOnNeoForgeWorldTest", "forgeOnNeoForgeServerBoot", "forgeOnNeoForgeEvents", "forgeOnNeoForgeContent",
            "forgeOnNeoForgeLinkCheck", "forgeOnNeoForgeLinkCheckAlone", "forgeOnNeoForgeLinkCheckAloneEntities",
            "forgeOnNeoForgeMixin",
            "forgeOnNeoForgeSharedMixin", "forgeOnNeoForgeEnvironment", "forgeOnNeoForgeExtensionPoint",
            "forgeOnNeoForgeAccessTransformer", "forgeOnNeoForgeAccessTransformerUnfit", "forgeOnNeoForgeModList",
            "forgeOnNeoForgeRegistries", "forgeOnNeoForgeNewRegistries", "forgeOnNeoForgeExtensions",
            "forgeOnNeoForgeEventSubscriber", "forgeOnNeoForgeCapabilities",
            "forgeOnNeoForgeConfig", "forgeOnNeoForgeNetwork", "forgeOnNeoForgeDataOnly", "forgeOnNeoForgeTooltip",
            "forgeOnNeoForgeTagsUpdated", "forgeOnNeoForgeModifyConstant", "forgeOnNeoForgeJarJar", "forgeOnNeoForgeNestedMod", "forgeOnNeoForgeItemExtensions",
            "forgeOnNeoForgeVersions", "forgeOnNeoForgeClientClasses", "forgeOnNeoForgePermission",
            "forgeOnNeoForgePermissionHandler", "forgeOnNeoForgeOnlyIn", "forgeOnNeoForgeLibraryMixin",
            // A client launch without a window (ADR-0051 54): the late path's rule is planned next to the adapter's.
            "forgeOnNeoForgeLateConstructionCheck",
            // The both-sides late mod on a server, where it is constructed at FML's stage (ADR-0051 54).
            "forgeOnNeoForgeLateSyncServer",
            // A Plexus Mod's data reload listener through NeoForge's reload event (ADR-0026 44).
            "neoForgePlexusReloadListeners",
        )
    }
    if (minecraft == "26.2") {
        dependsOn(
            "forgeOnNeoForgeHello", "forgeOnNeoForgeDiagnosed", "forgeOnNeoForgeFallback", "forgeBesideNeoForge",
            "forgeItemExtensions", "forgeVersions", "forgeNewRegistries", "forgeNestedMod", "forgeClientClasses", "forgePermission", "forgeOnlyIn",
            "forgeLibraryMixin",
        )
    }
}

// Performance with real Fabric mods (Fabric plan F7): the same startup and tick benchmarks as above, with the corpus's
// Fabric mods (as corpusFabric runs them on the game test server) in the Plexus Mod Loader variant. The vanilla variant runs no
// mods, so the difference is what those mods cost through Plexus Mod Loader, not Plexus Mod Loader against Fabric Loader.
val fabricBenchmarkMods = gameTestCorpus("fabric") + modJars(gameTestHarness)
// One benchmark comparison: the startup and tick benchmarks of every host loader wire the base task's launch spec, Plexus
// Mod Loader runtime, JDK, run count and transform cache the same way; only the mod set, the loader's own class path
// wiring and the description differ.
fun startupBenchmark(loader: String, mods: FileCollection, configure: dev.plexusmodloader.devtools.gradle.minecraft.StartupBenchmarkTask.() -> Unit) {
    tasks.register<dev.plexusmodloader.devtools.gradle.minecraft.StartupBenchmarkTask>("startupBenchmark$loader") {
        group = "verification"
        val base = tasks.named<dev.plexusmodloader.devtools.gradle.minecraft.StartupBenchmarkTask>("startupBenchmark")
        launchSpecFile.set(base.flatMap { it.launchSpecFile })
        // Through a Callable: base.map would make this task run the base benchmark too.
        plexusRuntime.from(Callable { base.get().plexusRuntime })
        devModJars.from(mods)
        javaLauncher.set(base.flatMap { it.javaLauncher })
        runs.convention(5)
        workDirectory.set(layout.buildDirectory.dir("plexus/startup-benchmark-${loader.lowercase()}"))
        transformCacheDirectory.set(base.flatMap { it.transformCacheDirectory })
        configure()
    }
}

fun tickBenchmark(loader: String, mods: FileCollection, configure: dev.plexusmodloader.devtools.gradle.minecraft.TickBenchmarkTask.() -> Unit) {
    tasks.register<dev.plexusmodloader.devtools.gradle.minecraft.TickBenchmarkTask>("tickBenchmark$loader") {
        group = "verification"
        val base = tasks.named<dev.plexusmodloader.devtools.gradle.minecraft.TickBenchmarkTask>("tickBenchmark")
        launchSpecFile.set(base.flatMap { it.launchSpecFile })
        // Through a Callable: base.map would make this task run the base benchmark too.
        plexusRuntime.from(Callable { base.get().plexusRuntime })
        devModJars.from(mods)
        probeAgent.from(tickProbe)
        javaLauncher.set(base.flatMap { it.javaLauncher })
        runs.convention(5)
        holdTicks.convention(1200)
        warmupTicks.convention(200)
        providers.gradleProperty("tickBenchmarkHeap").orNull?.let { heapSize = it }
        workDirectory.set(layout.buildDirectory.dir("plexus/tick-benchmark-${loader.lowercase()}"))
        transformCacheDirectory.set(base.flatMap { it.transformCacheDirectory })
        configure()
    }
}

startupBenchmark("Fabric", fabricBenchmarkMods) {
    description = "Game test server startup-to-exit time: vanilla versus Plexus Mod Loader with the corpus's Fabric mods."
    dependsOn(modCorpus)
}
tickBenchmark("Fabric", fabricBenchmarkMods) {
    description = "Server tick times, heap and GC: vanilla versus Plexus Mod Loader with the corpus's Fabric mods."
    dependsOn(modCorpus)
}
// The same comparisons with the corpus's Forge mods (Forge full support B7): MinecraftForge runs them on Plexus Mod
// Loader's side, with Forge's file systems on the class path as in the other Forge scenarios. Not a comparison with
// Forge's own launcher.
val forgeBenchmarkMods = gameTestCorpus("forge")
startupBenchmark("Forge", forgeBenchmarkMods) {
    description = "Game test server startup-to-exit time: vanilla versus Plexus Mod Loader with the corpus's Forge mods."
    dependsOn(modCorpus)
    plexusRuntime.from(forgeClassPath)
}
tickBenchmark("Forge", forgeBenchmarkMods) {
    description = "Server tick times, heap and GC: vanilla versus Plexus Mod Loader with the corpus's Forge mods."
    dependsOn(modCorpus)
    plexusRuntime.from(forgeClassPath)
}
// The same comparisons with the corpus's NeoForge mods (NeoForge full support N12): NeoForge runs them on Plexus Mod
// Loader's side (with Plexus Mod Loader's Java agent, as the launcher profile starts it, and the harness that ticks game
// tests, which NeoForge ticks only in development), as corpusNeoForge runs them. Not a comparison with NeoForge's own
// launcher.
val neoForgeBenchmarkMods = files(corpusRoot.map {
    it.dir("neoforge").asFileTree.matching {
        include("*.jar"); exclude(notOnNeoForgeServer); exclude(neoForgeClientClassesOnServer); exclude(brokenUnderNeoForge)
    }
}) + modJars(":test-mods:neoforge-gametest-harness")
startupBenchmark("NeoForge", neoForgeBenchmarkMods) {
    description = "Game test server startup-to-exit time: vanilla versus Plexus Mod Loader with the corpus's NeoForge mods."
    dependsOn(modCorpus)
    plexusJavaAgents.from(plexusAgentJar)
}
// Forge on NeoForge access transformers (ADR-0051): the startup of the same Forge on NeoForge game with the test mod's
// access transformer (plexus) and without it (plexusWithoutAt), alternating, no vanilla variant. The runs share one
// Plexus Mod Loader cache folder (plexus.reportDir), so NeoForge's and Forge's files are installed once, by the warm-up.
if (minecraft.startsWith("26.")) {
    startupBenchmark(
        "ForgeOnNeoForgeAccessTransformer",
        modJars(":test-mods:neoforge-gametest-harness", ":test-mods:forge-on-neoforge-access-transformer"),
    ) {
        description = "Game test server startup-to-exit time of a Forge on NeoForge game: a Forge mod with its access transformer versus the same mod without it."
        plexusJavaAgents.from(plexusAgentJar)
        vanilla.set(false)
        comparisonName.set("plexusWithoutAt")
        comparisonModJars.from(modJars(":test-mods:neoforge-gametest-harness"), forgeAccessTransformerModWithout)
        plexusSystemProperties.put("plexus.forgeOnNeoForge", "on")
        plexusSystemProperties.put(
            "plexus.reportDir",
            layout.buildDirectory.dir("plexus/startup-benchmark-forge-on-neoforge-cache").get().asFile.absolutePath,
        )
        // -PstartupBenchmarkColdCache: every run without Plexus Mod Loader's transform cache (a cold start of each class).
        if (providers.gradleProperty("startupBenchmarkColdCache").isPresent) {
            plexusSystemProperties.put("plexus.transformCacheDir", "none")
        }
        plexusExpectedOutput.add(
            "[forge_on_neoforge_access_transformer] Bootstrap.isBootstrapped public: true, Bootstrap.wrapStreams public: true, DetectedVersion.createFromJson public: true")
        comparisonExpectedOutput.add(
            "[forge_on_neoforge_access_transformer] Bootstrap.isBootstrapped public: false, Bootstrap.wrapStreams public: false, DetectedVersion.createFromJson public: false")
    }
}
tickBenchmark("NeoForge", neoForgeBenchmarkMods) {
    description = "Server tick times, heap and GC: vanilla versus Plexus Mod Loader with the corpus's NeoForge mods."
    dependsOn(modCorpus)
    plexusJavaAgents.from(plexusAgentJar)
}

// The same comparisons with the Quilt corpus (Quilt full support Q11): the Quilt-only builds and the mods they require,
// as corpusQuilt runs them on the game test server. Vanilla runs no mods, so the difference is what those mods cost
// through Plexus Mod Loader, not Plexus Mod Loader against Quilt Loader.
// Craftable Bucket of Sulfur Cube and its Easy variant list sulfur:tick in minecraft:tick but ship no such function, so
// the game refuses the whole minecraft:tick tag ("Couldn't load tag minecraft:tick as it is missing following
// references", vanilla's TagLoader) and no data pack's tick function runs, the benchmark's own included. Omni's common
// mixin on LivingEntity.jumpFromGround tests "instanceof LocalPlayer", a client class, so a server stops with
// NoClassDefFoundError as soon as a mob jumps (the benchmark's pigs do), under Quilt Loader too. They are left out of
// the benchmark only, so that it measures its workload.
// The data pack mods quiltDataBrokenOnGame names are left out as in corpusQuilt: on 26.3 their 26.2-format enchantments
// stop the registry load ("Registry loading errors", "No key type in MapLike[{"condition":...", found in
// startupBenchmarkQuilt on 2026-11-04), which no benchmark can start past; it is the corpus's data, not the bridge.
val quiltBenchmarkMods = files(corpusRoot.map {
    it.dir("quilt").asFileTree.matching {
        include("*.jar")
        exclude(notOnGameTestServer)
        exclude(quiltDataBrokenOnGame)
        exclude("craftable-bucket-of-sulfur-cube-*.jar", "omni-*.jar")
    }
}) + modJars(gameTestHarness)
startupBenchmark("Quilt", quiltBenchmarkMods) {
    description = "Game test server startup-to-exit time: vanilla versus Plexus Mod Loader with the Quilt mod corpus."
    dependsOn(modCorpusQuilt)
}
tickBenchmark("Quilt", quiltBenchmarkMods) {
    description = "Server tick times, heap and GC: vanilla versus Plexus Mod Loader with the Quilt mod corpus."
    dependsOn(modCorpusQuilt)
}

// Plexus Mod Loader against Sinytra Connector on real NeoForge (docs/PERFORMANCE.md, measurement 9): the same startup and
// tick benchmarks with a third variant, a NeoForge 26.2.0.93 dedicated server installed by NeoForge's own installer
// (installNeoForgeReferenceServer; Plexus Mod Loader is not involved there) with Sinytra Connector, Forgified Fabric API
// and Launchpad, the mods Connector's README lists as required (compat/connector-reference-26.2.json, pinned by SHA-512
// like the corpus). Both sides run only the corpus's Fabric mods that both load on the game test server (checked
// 2026-10-24 by running each side with the whole corpus): Fabric API on the Plexus Mod Loader side, Forgified Fabric API
// on the Connector side, each side's own equivalent. Each side also gets its own game test harness: Fabric API freezes
// registries only from the dedicated server's main (fabric-gametest-harness), and NeoForge in production ticks no game
// tests (neoforge-gametest-harness). Left out because Connector does not load them (each one stops the server):
// - architectury, balm, lithium: a Mixin fails its injection check on a method NeoForge patched
//   (MixinBaseSpawner.checkSpawnerSpawn, LivingEntityMixin.clearAllEffects, block.hopper.LevelMixin).
// - puzzleslib: Connector's jar transformer stops on one of its Mixin classes ("Error parsing property 'slice'").
// - ForgeConfigAPIPort (Fabric build): it ships its own net.neoforged.fml.config classes, and NeoForge's own fail to
//   link (LinkageError, loader constraint violation on IConfigSpec).
// - zoomify: its universal jar also has a neoforge.mods.toml, which NeoForge reads, and asks for the language provider
//   klf (KotlinLangForge), which is not installed; it is a client mod.
// Connector loads lambdynamiclights (and the libraries it nests) on the server too, which Plexus Mod Loader leaves out as
// client-only (PLEXUS-COMPAT-108, as Fabric Loader does), so it is not in the common set either.
if (minecraft == "26.2") {
    val modCorpusConnector = tasks.register<dev.plexusmodloader.devtools.gradle.minecraft.ModCorpusTask>("modCorpusConnector") {
        group = "verification"
        description = "Downloads Sinytra Connector and the mods it requires, listed in compat/connector-reference-$minecraft.json."
        lockFile = layout.projectDirectory.file("compat/connector-reference-$minecraft.json")
        outputDirectory = corpusRoot
        gameVersion = minecraft
        loaders = listOf("connector")
        // The lock lists Connector and its requirements by hand; there is nothing to rebuild from Modrinth's top list.
        refresh = false
        topPerLoader = 0
    }
    val neoForgeReference = libs.versions.neoforge.get()
    val installNeoForgeReferenceServer =
        tasks.register<dev.plexusmodloader.devtools.gradle.minecraft.NeoForgeServerInstallTask>("installNeoForgeReferenceServer") {
            group = "verification"
            description = "Installs a real NeoForge $neoForgeReference dedicated server with NeoForge's own installer (network), for the Connector benchmark."
            neoForgeVersion = neoForgeReference
            // The installer Plexus Mod Loader itself checks for 26.2 (plexus-bridge-forge, neoforge-releases.properties).
            installerSha1 = "70f09ae3a331bea6f247a20f08219eda00c15e4b"
            javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
            serverDirectory.set(layout.buildDirectory.dir("plexus/neoforge-reference/$neoForgeReference/server"))
        }
    val connectorCommonMods = listOf(
        "appleskin-fabric-*", "cloth-config-*", "collective-*", "entityculling-fabric-*", "fabric-language-kotlin-*",
        "fancymenu_fabric_*", "ferritecore-*-fabric", "geckolib-fabric-*", "Jade-*-Fabric-*", "jei-*-fabric-*",
        "konkrete_fabric_*", "melody_fabric_*", "mezz_config-*-fabric-*", "notenoughanimations-fabric-*",
        "placeholder-api-*", "skinlayers3d-fabric-*", "veinminer-fabric-*", "voicechat-fabric-*",
        "yet_another_config_lib_v3-*-fabric",
    ).map { "$it.jar" }
    val connectorPlexusMods = files(corpusRoot.map {
        it.dir("fabric").asFileTree.matching { include(connectorCommonMods); include("fabric-api-*.jar") }
    }) + modJars(gameTestHarness)
    val connectorReferenceMods = files(corpusRoot.map { it.dir("fabric").asFileTree.matching { include(connectorCommonMods) } }) +
        files(corpusRoot.map { it.dir("connector").asFileTree.matching { include("*.jar") } }) +
        modJars(":test-mods:neoforge-gametest-harness")
    // Every run must load the same mods: Plexus Mod Loader's count (nested jars included; the 23 not loaded are older
    // copies of nested libraries and Fabric API's client modules), and FML's mod list (its "Name version (id)" lines).
    val connectorPlexusExpected = listOf("[Plexus Mod Loader] Foreign mods: 89 loaded, 23 not loaded")
    val connectorReferenceExpected = listOf(
        "Sinytra Connector 3.1.0-beta.3+26.2 (connector)", "Forgified Fabric API 0.161.0+26.2+4.0.2 (fabric_api)",
        "Launchpad 1.10.2+26.2 (launchpad)", "AppleSkin 3.0.10+mc26.2 (appleskin)",
        "Cloth Config v26.2 26.2.155 (cloth_config)", "Collective 8.60 (collective)", "EntityCulling 1.11.3 (entityculling)",
        "Fabric Language Kotlin 1.14.2+kotlin.2.4.21 (fabric_language_kotlin)", "FancyMenu 3.9.14 (fancymenu)",
        "FerriteCore 9.0.0 (ferritecore)", "GeckoLib 5 5.5.5 (geckolib)", "Jade 26.2.11+fabric (jade)",
        "Just Enough Items 30.47.0.239 (jei)", "Konkrete 1.11.1 (konkrete)", "Melody 1.0.17 (melody)",
        "MezzConfig 0.6.8 (mezz_config)", "NotEnoughAnimations 1.12.5 (notenoughanimations)",
        "Placeholder API 3.1.0-beta.1+26.2 (placeholder_api)", "3d-Skin-Layers 1.11.4 (skinlayers3d)",
        "Veinminer 2.12.1 (veinminer)", "Simple Voice Chat 2.6.24+26.2 (voicechat)",
        "YetAnotherConfigLib 3.9.7+26.2-fabric (yet_another_config_lib_v3)",
    )
    startupBenchmark("Connector", connectorPlexusMods) {
        description = "Game test server startup: vanilla, Plexus Mod Loader with Fabric mods, and NeoForge with Sinytra Connector and the same Fabric mods."
        dependsOn(modCorpus, modCorpusConnector, installNeoForgeReferenceServer)
        // -PstartupBenchmarkRuns=<n>; -PtickBenchmarkHeap=<size> pins the heap of all three variants, as in the tick run.
        providers.gradleProperty("startupBenchmarkRuns").orNull?.let { runs = it.toInt() }
        providers.gradleProperty("tickBenchmarkHeap").orNull?.let { heapSize = it }
        referenceName = "connector"
        referenceServer.set(installNeoForgeReferenceServer.flatMap { it.serverDirectory })
        referenceNeoForgeVersion = neoForgeReference
        referenceModJars.from(connectorReferenceMods)
        plexusExpectedOutput.set(connectorPlexusExpected)
        referenceExpectedOutput.set(connectorReferenceExpected)
    }
    tickBenchmark("Connector", connectorPlexusMods) {
        description = "Server tick times, heap and GC: vanilla, Plexus Mod Loader with Fabric mods, and NeoForge with Sinytra Connector and the same Fabric mods."
        dependsOn(modCorpus, modCorpusConnector, installNeoForgeReferenceServer)
        providers.gradleProperty("tickBenchmarkRuns").orNull?.let { runs = it.toInt() }
        providers.gradleProperty("tickBenchmarkTicks").orNull?.let { holdTicks = it.toInt() }
        referenceName = "connector"
        referenceServer.set(installNeoForgeReferenceServer.flatMap { it.serverDirectory })
        referenceNeoForgeVersion = neoForgeReference
        referenceModJars.from(connectorReferenceMods)
        plexusExpectedOutput.set(connectorPlexusExpected)
        referenceExpectedOutput.set(connectorReferenceExpected)
    }
}

// Milestone C: one-to-one comparisons with a loader's own launch, the same mods on both sides.
//
// Client frame times (mean FPS, 1% low FPS, p50/p95/p99), a third variant next to vanilla and Plexus Mod Loader: Fabric
// Loader's own Knot launcher (KnotClient with Fabric Loader and its libraries on the class path, as the launcher profile
// of Fabric's installer starts it), both with the corpus's Fabric mods. Opens game windows with a cooldown between them,
// like the base frame benchmark; run it on its own after the headless checks. Forge's and NeoForge's own clients need a
// launcher profile written by their installers, which no task here sets up yet, so they have no client comparison.
val fabricLoaderReference = configurations.create("fabricLoaderReference") {
    isCanBeConsumed = false
}
dependencies {
    fabricLoaderReference(libs.fabric.loader)
    fabricLoaderReference(libs.sponge.mixin)
    fabricLoaderReference(libs.mixinextras.common)
}
val fabricClientBenchmarkMods = gameTestCorpus("fabric")
tasks.register<dev.plexusmodloader.devtools.gradle.minecraft.FrameBenchmarkTask>("frameBenchmarkPureFabric") {
    group = "verification"
    description = "Client frame times: vanilla, Plexus Mod Loader and Fabric Loader's own launcher, the last two with the corpus's Fabric mods."
    dependsOn(modCorpus)
    val base = tasks.named<dev.plexusmodloader.devtools.gradle.minecraft.FrameBenchmarkTask>("frameBenchmark")
    launchSpecFile.set(base.flatMap { it.launchSpecFile })
    // Through a Callable: base.map would make this task run the base benchmark too.
    plexusRuntime.from(Callable { base.get().plexusRuntime })
    devModJars.from(fabricClientBenchmarkMods)
    probeAgent.from(tickProbe)
    javaLauncher.set(base.flatMap { it.javaLauncher })
    sourceWorld.set(base.flatMap { it.sourceWorld })
    transformCacheDirectory.set(base.flatMap { it.transformCacheDirectory })
    providers.gradleProperty("frameBenchmarkRuns").orNull?.let { runs = it.toInt() }
    providers.gradleProperty("frameBenchmarkSeconds").orNull?.let { measureSeconds = it.toInt() }
    providers.gradleProperty("frameBenchmarkCooldown").orNull?.let { cooldownSeconds = it.toInt() }
    workDirectory.set(layout.buildDirectory.dir("plexus/frame-benchmark-purefabric"))
    referenceName = "fabric"
    referenceRuntime.from(fabricLoaderReference)
    referenceMainClass = "net.fabricmc.loader.impl.launch.knot.KnotClient"
    referenceModJars.from(fabricClientBenchmarkMods)
    // Fabric Loader names itself when it starts the game; without that line the reference run measured something else.
    referenceExpectedOutput.set(listOf("with Fabric Loader ${libs.versions.fabricLoader.get()}"))
}

// Server startup and tick times, heap and GC: NeoForge's own dedicated server (installed by NeoForge's installer, as for
// the Connector benchmark; Plexus Mod Loader is not involved there) against Plexus Mod Loader running NeoForge, both with
// the corpus's NeoForge mods and the harness that ticks game tests. 26.2 only, where the reference installer is pinned.
// Fabric Loader's and MinecraftForge's own servers are not wired as a reference variant yet.
if (minecraft == "26.2") {
    val neoForgeReferenceVersion = libs.versions.neoforge.get()
    val neoForgeReferenceInstall = tasks.named<dev.plexusmodloader.devtools.gradle.minecraft.NeoForgeServerInstallTask>(
        "installNeoForgeReferenceServer",
    )
    startupBenchmark("PureNeoForge", neoForgeBenchmarkMods) {
        description = "Game test server startup: vanilla, Plexus Mod Loader with NeoForge, and NeoForge's own server, the last two with the corpus's NeoForge mods."
        dependsOn(modCorpus, neoForgeReferenceInstall)
        plexusJavaAgents.from(plexusAgentJar)
        providers.gradleProperty("startupBenchmarkRuns").orNull?.let { runs = it.toInt() }
        providers.gradleProperty("tickBenchmarkHeap").orNull?.let { heapSize = it }
        referenceName = "neoforge"
        referenceServer.set(neoForgeReferenceInstall.flatMap { it.serverDirectory })
        referenceNeoForgeVersion = neoForgeReferenceVersion
        referenceModJars.from(neoForgeBenchmarkMods)
    }
    tickBenchmark("PureNeoForge", neoForgeBenchmarkMods) {
        description = "Server tick times, heap and GC: vanilla, Plexus Mod Loader with NeoForge, and NeoForge's own server, the last two with the corpus's NeoForge mods."
        dependsOn(modCorpus, neoForgeReferenceInstall)
        plexusJavaAgents.from(plexusAgentJar)
        providers.gradleProperty("tickBenchmarkRuns").orNull?.let { runs = it.toInt() }
        providers.gradleProperty("tickBenchmarkTicks").orNull?.let { holdTicks = it.toInt() }
        referenceName = "neoforge"
        referenceServer.set(neoForgeReferenceInstall.flatMap { it.serverDirectory })
        referenceNeoForgeVersion = neoForgeReferenceVersion
        referenceModJars.from(neoForgeBenchmarkMods)
    }
}

// A Plexus Mod with a channel, synchronised data and a configuration exchange joins a world next to NeoForge (ADR-0026 45;
// opens a window, run it alone after the headless checks). NeoForge gets the Plexus codecs from its own codec lookup.
if (minecraft.startsWith("26.")) {
    clientWorldReload("nativeShowcaseOnNeoForgeClient") {
        description = "Opens a world in a NeoForge client with a Plexus Mod that uses channels, synchronised data and a configuration exchange (opens a window)."
        javaAgents.from(plexusAgentJar)
        devModJars.from(modJars(":examples:native-showcase-mod", ":test-mods:neoforge-gametest-harness"))
        worldName.set("plexus_channels_neoforge")
        runDirectory.set(layout.buildDirectory.dir("plexus/native-showcase-neoforge-client-$minecraft"))
        timeoutSeconds.set(240)
        systemProperties.add("native_showcase.leaveAfterDemo=true")
        expectedOutput.addAll("joined the game", "[native_showcase] Client left the world")
        unexpectedOutput.addAll("may not be sent to the client", "PLEXUS-COMPAT-234")
    }
}

// The windows of the 3.0.0 review (2026-12-24). Each opens a window: run them one at a time after the headless checks.
fun joinWindow(
    name: String,
    vararg mods: String,
    configure: dev.plexusmodloader.devtools.gradle.minecraft.ClientWorldReloadTask.() -> Unit,
) = clientWorldReload(name) {
    devModJars.from(modJars(*mods))
    worldName.set("plexus_review")
    runDirectory.set(layout.buildDirectory.dir("plexus/$name-$minecraft"))
    timeoutSeconds.set(240)
    configure()
}
if (minecraft.startsWith("26.")) {
    // A Fabric mod's fluid has no NeoForge fluid type; Forge's fluid models are registered around it.
    joinWindow(
        "fabricFluidWithForgeOnNeoForge",
        clientSession("neoforge"), ":test-mods:forge-on-neoforge-hello", ":test-mods:fabric-fluid-only",
    ) {
        description = "Opens a world in a NeoForge client with a Forge mod and a Fabric mod that adds a fluid (opens a window)."
        javaAgents.from(plexusAgentJar)
        // The default of a player's launch; a development launch adds no Fabric API.
        systemProperties.add("plexus.fabricApi=on")
        expectedOutput.addAll("[fabric_fluid_only] registered a fluid", "joined the game")
        expectedOutput.addAll(clientSessionLines("neoforge"))
    }
    // ADR-0066: a world with a Forge mod's block, and a Forge repository that does not answer (a proxy on a closed port,
    // for a computer that needs no proxy). The game stops before the world loads, so the block stays in the save.
    joinWindow(
        "savedWorldForgeMavenDown",
        ":test-mods:plexus-client-session", ":test-mods:neoforge-hello", ":test-mods:forge-on-neoforge-content",
    ) {
        description = "Starts a client whose world has a Forge mod's block while Forge cannot be downloaded: the game stops before the world loads (opens a window)."
        dependsOn("forgeOnNeoForgeContent")
        sourceWorld.set(layout.buildDirectory.dir("plexus/scenarios/forgeOnNeoForgeContent/universe/gametestworld"))
        javaAgents.from(plexusAgentJar)
        classpath.from(forgeClassPath)
        systemProperties.addAll(
            "https.proxyHost=127.0.0.1",
            "https.proxyPort=9",
            "http.nonProxyHosts=localhost|127.*|*.neoforged.net|*.mojang.com|*.minecraft.net|*.minecraftservices.com",
        )
        expectedOutput.add("PLEXUS-COMPAT-233")
        unexpectedOutput.add("joined the game")
    }
}
// Real Fabric API next to each host, up to playing in a world: on 1.21.x its payloads and the host's share the connection.
if (minecraft == "1.21.1" || minecraft == "1.21.11") {
    for ((name, host) in listOf("fabricApiJoinNeoForge" to "neoforge", "fabricApiJoinForge" to "fabric")) {
        joinWindow(name, clientSession(host), ":test-mods:fabric-entrypoint-only") {
            description = "Joins a world with real Fabric API next to ${if (host == "neoforge") "NeoForge" else "MinecraftForge"} (opens a window)."
            dependsOn(modCorpus)
            devModJars.from(corpusRoot.map { it.dir("fabric").asFileTree.matching { include("fabric-api-*.jar") } })
            if (host == "neoforge") {
                javaAgents.from(plexusAgentJar)
                devModJars.from(
                    modJars(if (neoForgeOnModLauncher) ":test-mods:neoforge-fml4-hello" else ":test-mods:neoforge-gametest-harness"),
                )
            } else {
                classpath.from(forgeClassPath)
                systemProperties.add("plexus.forge=always")
            }
            expectedOutput.add("joined the game")
            expectedOutput.addAll(clientSessionLines(host))
        }
    }
}
if (minecraft == "26.2" || minecraft == "26.3") {
    joinWindow("fabricApiHostCheckClient", clientSession("neoforge"), ":test-mods:fabric-api-host-check") {
        description = "Joins a world on NeoForge with real Fabric API and a Fabric mod that uses the parts fixed in 3.0.0 (opens a window)."
        dependsOn(modCorpus)
        javaAgents.from(plexusAgentJar)
        devModJars.from(corpusRoot.map { it.dir("fabric").asFileTree.matching { include("fabric-api-*.jar") } })
        expectedOutput.add("joined the game")
        expectedOutput.addAll(clientSessionLines("neoforge"))
    }
}
