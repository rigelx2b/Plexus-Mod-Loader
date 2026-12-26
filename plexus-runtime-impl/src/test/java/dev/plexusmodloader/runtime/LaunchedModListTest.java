package dev.plexusmodloader.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.compat.bridge.BridgeAssessment;
import dev.plexusmodloader.compat.bridge.BridgeLaunchContext;
import dev.plexusmodloader.compat.bridge.CompatibilityFinding;
import dev.plexusmodloader.compat.bridge.CompatibilityStatus;
import dev.plexusmodloader.compat.bridge.GameHost;
import dev.plexusmodloader.game.version.layer.ModListEntry;
import dev.plexusmodloader.game.version.layer.ModListEntry.State;
import dev.plexusmodloader.runtime.diagnostics.StartupReport;
import dev.plexusmodloader.runtime.discovery.DiscoveredModFile;
import dev.plexusmodloader.runtime.discovery.ForeignModResolver;
import dev.plexusmodloader.runtime.discovery.ModFileKind;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Every mod of a launch for the mod list, and which of the left-out ones the player is told about (ADR-0060). */
class LaunchedModListTest {

    private static final Path MODS = Path.of("mods");
    private static final Path TRANSLATED = Path.of(".plexus", "translated-mods", "1.21.1");

    /**
     * On Minecraft before 26.1 a Fabric mod runs from the copy translated to Mojang's names, not from the jar in the
     * mods folder; it is still an installed mod, and when it is not loaded the player is told (it was not, for Zoomify
     * without Fabric API, PLEXUS-COMPAT-111).
     */
    @Test
    void aTranslatedCopyOfAJarInTheModsFolderIsInstalled() {
        DiscoveredModFile zoomifyFile =
                new DiscoveredModFile(MODS.resolve("zoomify-2.15.2.jar"), ModFileKind.FABRIC, Optional.empty());
        ForeignModResolver.ForeignMod zoomify =
                mod("zoomify", "Zoomify", TRANSLATED.resolve("zoomify-2.15.2-d51e9.jar"), null, "PLEXUS-COMPAT-111");

        Set<Path> installed = LaunchedModList.installedJars(List.of(zoomifyFile), List.of(zoomify));

        assertTrue(installed.contains(zoomifyFile.path()));
        assertTrue(installed.contains(zoomify.jar()));
        assertEquals(
                List.of("zoomify"),
                PlexusRuntime.leftOutMods(List.of(), List.of(zoomify), List.of(), installed, List.of(), Set.of()));
    }

    /** NeoForge 21.1 with Fabric API and Mod Menu: only Mod Menu is for the notice, Fabric API's modules are quiet. */
    @Test
    void installedModsThatDoNotRunAreNotLoadedAndBundledOnesAreLeftOut() {
        Path fabricApiJar = TRANSLATED.resolve("fabric-api-0.116.17.jar");
        ForeignModResolver.ForeignMod fabricApi = mod("fabric-api", "Fabric API", fabricApiJar, null);
        ForeignModResolver.ForeignMod screenApi = mod(
                "fabric-screen-api-v1",
                "Fabric Screen API (v1)",
                Path.of("nested", "fabric-screen-api-v1.jar"),
                fabricApiJar,
                "PLEXUS-COMPAT-224");
        ForeignModResolver.ForeignMod apiBase =
                mod("fabric-api-base", "Fabric API Base", Path.of("nested", "fabric-api-base.jar"), fabricApiJar);
        ForeignModResolver.ForeignMod modMenu =
                mod("modmenu", "Mod Menu", TRANSLATED.resolve("modmenu-11.0.5.jar"), null, "PLEXUS-COMPAT-224");
        ForeignModResolver.ForeignMod serverOnly =
                mod("server_tool", "Server Tool", TRANSLATED.resolve("server_tool.jar"), null, "PLEXUS-COMPAT-108");
        ForeignModResolver.ForeignMod fabricYacl =
                mod("yet_another_config_lib_v3", "YetAnotherConfigLib", TRANSLATED.resolve("yacl-fabric.jar"), null);
        Path jadeJar = MODS.resolve("Jade-1.21.1-NeoForge-15.10.6.jar");
        BridgeLaunchContext.LoadedMod jade = new BridgeLaunchContext.LoadedMod(
                "NeoForge", "jade", "15.10.6+neoforge", "Jade", List.of(), jadeJar, null, null, true);
        BridgeLaunchContext.LoadedMod neoForge = new BridgeLaunchContext.LoadedMod(
                "NeoForge", "neoforge", "21.1.265", "NeoForge", List.of(), MODS, null, null, true);
        Set<Path> installed = Set.of(fabricApiJar, modMenu.jar(), serverOnly.jar(), fabricYacl.jar(), jadeJar);

        List<ModListEntry> entries = new LaunchedModList(
                        List.of(new ModListEntry("showcase", "Showcase", "1.0.0", "Plexus", State.LOADED, "", "")),
                        List.of(jade, neoForge),
                        Set.of("jade", "neoforge"),
                        List.of(fabricApi, screenApi, apiBase, modMenu, serverOnly),
                        List.of(fabricApi, apiBase),
                        List.of(fabricYacl),
                        installed,
                        List.of(new StartupReport.BlockedFile(
                                "notes.txt.jar", "UNKNOWN", "NotAMod", "PLEXUS-DISCOVERY-002")),
                        List.of("neoforge_unmet"),
                        "NeoForge",
                        Set.of("modmenu", "notes.txt.jar", "neoforge_unmet"))
                .entries();

        assertEquals(
                List.of(
                        new ModListEntry("showcase", "Showcase", "1.0.0", "Plexus", State.LOADED, "", ""),
                        new ModListEntry("jade", "Jade", "15.10.6+neoforge", "NeoForge", State.LOADED, "", ""),
                        new ModListEntry("fabric-api", "Fabric API", "1.0.0", "Fabric", State.LOADED, "", ""),
                        new ModListEntry(
                                "fabric-screen-api-v1",
                                "Fabric Screen API (v1)",
                                "1.0.0",
                                "Fabric",
                                State.LEFT_OUT,
                                "PLEXUS-COMPAT-224",
                                "fabric-api"),
                        new ModListEntry(
                                "fabric-api-base",
                                "Fabric API Base",
                                "1.0.0",
                                "Fabric",
                                State.LOADED,
                                "",
                                "fabric-api"),
                        new ModListEntry(
                                "modmenu", "Mod Menu", "1.0.0", "Fabric", State.NOT_LOADED, "PLEXUS-COMPAT-224", ""),
                        new ModListEntry(
                                "server_tool",
                                "Server Tool",
                                "1.0.0",
                                "Fabric",
                                State.LEFT_OUT,
                                "PLEXUS-COMPAT-108",
                                ""),
                        new ModListEntry(
                                "yet_another_config_lib_v3",
                                "YetAnotherConfigLib",
                                "1.0.0",
                                "Fabric",
                                State.LEFT_OUT,
                                "PLEXUS-COMPAT-139",
                                ""),
                        new ModListEntry(
                                "notes.txt.jar", "notes.txt.jar", "", "", State.NOT_LOADED, "PLEXUS-DISCOVERY-002", ""),
                        new ModListEntry("neoforge_unmet", "neoforge_unmet", "", "NeoForge", State.NOT_LOADED, "", "")),
                entries);
    }

    /** A host module bundled in a host mod's jar (NeoForge's jar-in-jar) sits under that mod. */
    @Test
    void aHostModBundledInAnotherSitsUnderIt() {
        Path container = MODS.resolve("sodium-neoforge.jar");
        BridgeLaunchContext.LoadedMod sodium = new BridgeLaunchContext.LoadedMod(
                "NeoForge", "sodium", "0.6.0", "Sodium", List.of(), container, null, null, true);
        BridgeLaunchContext.LoadedMod library = new BridgeLaunchContext.LoadedMod(
                "NeoForge",
                "sodium_lib",
                "1.0",
                "",
                List.of(),
                Path.of("x.jar"),
                container,
                "META-INF/jarjar/x.jar",
                true);

        List<ModListEntry> entries = new LaunchedModList(
                        List.of(),
                        List.of(sodium, library),
                        Set.of("sodium", "sodium_lib"),
                        List.of(),
                        List.of(),
                        List.of(),
                        Set.of(container),
                        List.of(),
                        List.of(),
                        "NeoForge",
                        Set.of())
                .entries();

        assertEquals("sodium", entries.get(1).container());
        assertEquals("sodium_lib", entries.get(1).name());
    }

    /** Forge on NeoForge: NeoForge's own list has no Forge mods, but they run and the player counts them. */
    @Test
    void theForgeModsNeoForgeRunsAreAmongTheHostsMods() {
        BridgeLaunchContext.LoadedMod jade = hosted("NeoForge", "jade");
        BridgeLaunchContext.LoadedMod fusion = hosted("MinecraftForge", "fusion");
        GameHost host = (GameHost) Proxy.newProxyInstance(
                GameHost.class.getClassLoader(),
                new Class<?>[] {GameHost.class},
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "mods" -> List.of(jade);
                    case "forgeMods" -> List.of(fusion, hosted("MinecraftForge", "jade"));
                    default -> throw new UnsupportedOperationException(method.getName());
                });

        List<BridgeLaunchContext.LoadedMod> mods = PlexusRuntime.hostMods(Optional.of(host));

        assertEquals(List.of(jade, fusion), mods);
        assertEquals(
                List.of("NeoForge", "Forge"),
                new LaunchedModList(
                                List.of(),
                                mods,
                                Set.of("jade"),
                                List.of(),
                                List.of(),
                                List.of(),
                                Set.of(),
                                List.of(),
                                List.of(),
                                "NeoForge",
                                Set.of())
                        .entries().stream().map(ModListEntry::loader).toList());
    }

    /**
     * Forge on NeoForge: a Forge mod left out has the Forge bridge's codes for a game without Forge first ({@code 201});
     * the reason to show is why it does not run beside NeoForge, also for a jar the Fabric bridge read.
     */
    @Test
    void aForgeModLeftOutBesideNeoForgeShowsThatReason() {
        ForeignModResolver.ForeignMod crashAssistant = mod(
                "crash_assistant",
                "Crash Assistant",
                MODS.resolve("CrashAssistant.jar"),
                null,
                "PLEXUS-COMPAT-201",
                "PLEXUS-COMPAT-229");

        ModListEntry entry = new LaunchedModList(
                        List.of(),
                        List.of(),
                        Set.of(),
                        List.of(crashAssistant),
                        List.of(),
                        List.of(),
                        Set.of(crashAssistant.jar()),
                        List.of(),
                        List.of(),
                        "NeoForge",
                        Set.of("crash_assistant"))
                .entries()
                .getFirst();

        assertEquals("PLEXUS-COMPAT-229", entry.code());
        assertEquals("Forge", entry.loader());
    }

    private static BridgeLaunchContext.LoadedMod hosted(String loader, String id) {
        return new BridgeLaunchContext.LoadedMod(
                loader, id, "1.0", id, List.of(), MODS.resolve(loader + id + ".jar"), null, null, true);
    }

    private static ForeignModResolver.ForeignMod mod(
            String id, String name, Path jar, Path container, String... blockingCodes) {
        List<CompatibilityFinding> findings = Arrays.stream(blockingCodes)
                .map(code -> new CompatibilityFinding(code, true, "test", "test"))
                .toList();
        BridgeAssessment assessment = BridgeAssessment.of(
                        "Fabric", id, "1.0.0", findings, List.of(), CompatibilityStatus.EXPERIMENTAL)
                .withName(name);
        return new ForeignModResolver.ForeignMod(
                jar, null, assessment, container, container == null ? null : "META-INF/jars/" + jar.getFileName());
    }
}
