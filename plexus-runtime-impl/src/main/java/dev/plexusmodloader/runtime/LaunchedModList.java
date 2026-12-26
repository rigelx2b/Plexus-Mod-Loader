package dev.plexusmodloader.runtime;

import dev.plexusmodloader.compat.bridge.BridgeLaunchContext;
import dev.plexusmodloader.game.version.layer.ModListEntry;
import dev.plexusmodloader.game.version.layer.ModListEntry.State;
import dev.plexusmodloader.runtime.diagnostics.StartupReport;
import dev.plexusmodloader.runtime.discovery.DiscoveredModFile;
import dev.plexusmodloader.runtime.discovery.ForeignModResolver;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Every mod of one launch, whatever its loader, for the mod list and the notice of mods that are not loaded
 * ({@code LoadedModCounts.mods}, ADR-0060): the Plexus mods, the host's mods, the other loaders' mods the bridges
 * assessed (loaded or not, bundled ones included), the mods the host's own build stands in for, the files that are not
 * mods Plexus Mod Loader runs, and the mods the host left out.
 *
 * <p>Which left-out mods the player is told about is decided before, by the same rule as the title screen's lines
 * ({@code PlexusRuntime.leftOutMods} and the installed mods left out for the host's patch): those are {@link
 * State#NOT_LOADED}; every other mod that does not run is {@link State#LEFT_OUT}, shown only in the list and the log.
 *
 * <p>Thread: confined to the launching thread.
 */
final class LaunchedModList {

    /** The code of a Forge mod left out while NeoForge hosts the game and runs others. */
    private static final String FORGE_ON_NEOFORGE = "PLEXUS-COMPAT-229";

    private final List<ModListEntry> plexusMods;
    private final List<BridgeLaunchContext.LoadedMod> hostMods;
    private final Set<String> hostNeoForgeModIds;
    private final List<ForeignModResolver.ForeignMod> foreignMods;
    private final Set<ForeignModResolver.ForeignMod> loadedForeignMods;
    private final List<ForeignModResolver.ForeignMod> hostBuiltMods;
    private final Set<Path> installedJars;
    private final List<StartupReport.BlockedFile> blockedFiles;
    private final List<String> hostLeftOutMods;
    private final String hostLoader;
    private final Set<String> notified;

    /**
     * @param plexusMods the Plexus mods that run
     * @param hostMods the mods the host runs ({@code GameHost.mods()})
     * @param hostNeoForgeModIds of those, the IDs that are NeoForge mods; the others are Forge mods
     * @param foreignMods every other loader's mod the bridges assessed, bundled ones included
     * @param loadedForeignMods of those, the ones that run
     * @param hostBuiltMods other loaders' mods left out because the host runs its own build of them ({@code 139})
     * @param installedJars the jars of the mods folder, the copies made of them, and the host modules standing in for
     *     them ({@link #installedJars})
     * @param blockedFiles the files Plexus Mod Loader did not run as mods, with their codes
     * @param hostLeftOutMods the IDs the host left out ({@code GameHost.leftOutMods()})
     * @param hostLoader the host's loader, {@code NeoForge} or {@code Forge}; empty without a host
     * @param notified the IDs and file names of the left-out mods the player is told about
     */
    LaunchedModList(
            List<ModListEntry> plexusMods,
            List<BridgeLaunchContext.LoadedMod> hostMods,
            Set<String> hostNeoForgeModIds,
            List<ForeignModResolver.ForeignMod> foreignMods,
            Collection<ForeignModResolver.ForeignMod> loadedForeignMods,
            List<ForeignModResolver.ForeignMod> hostBuiltMods,
            Set<Path> installedJars,
            List<StartupReport.BlockedFile> blockedFiles,
            List<String> hostLeftOutMods,
            String hostLoader,
            Set<String> notified) {
        this.plexusMods = List.copyOf(plexusMods);
        this.hostMods = List.copyOf(hostMods);
        this.hostNeoForgeModIds = Set.copyOf(hostNeoForgeModIds);
        this.foreignMods = List.copyOf(foreignMods);
        this.loadedForeignMods = new HashSet<>(loadedForeignMods);
        this.hostBuiltMods = List.copyOf(hostBuiltMods);
        this.installedJars = Set.copyOf(installedJars);
        this.blockedFiles = List.copyOf(blockedFiles);
        this.hostLeftOutMods = List.copyOf(hostLeftOutMods);
        this.hostLoader = hostLoader;
        this.notified = Set.copyOf(notified);
    }

    /**
     * The jars whose mods the player installed: those of the mods folder ({@code files}) and the copies Plexus Mod
     * Loader made of them to run (a Fabric mod for Minecraft before 26.1 runs from its copy in Mojang's names, ADR-0037),
     * which {@code assessed} name. Nested jars are not among them.
     */
    static Set<Path> installedJars(List<DiscoveredModFile> files, List<ForeignModResolver.ForeignMod> assessed) {
        Set<Path> jars = new HashSet<>();
        files.forEach(file -> jars.add(file.path()));
        for (ForeignModResolver.ForeignMod mod : assessed) {
            if (!mod.nested()) {
                jars.add(mod.jar());
            }
        }
        return jars;
    }

    /** The entries: Plexus mods, the host's, the other loaders', then the files and mods left out before those ran. */
    List<ModListEntry> entries() {
        Map<Path, String> idsByJar = new HashMap<>();
        for (BridgeLaunchContext.LoadedMod mod : hostMods) {
            if (mod.jar() != null) {
                idsByJar.putIfAbsent(mod.jar(), mod.modId());
            }
        }
        for (ForeignModResolver.ForeignMod mod : foreignMods) {
            idsByJar.putIfAbsent(mod.jar(), mod.assessment().modId());
        }
        List<ModListEntry> entries = new ArrayList<>(plexusMods);
        Set<String> listed = new HashSet<>();
        plexusMods.forEach(mod -> listed.add(mod.id()));
        for (BridgeLaunchContext.LoadedMod mod : hostMods) {
            if (LoadedModCounter.NOT_MODS.contains(mod.modId())) {
                continue;
            }
            String loader = hostNeoForgeModIds.contains(mod.modId()) ? LoadedModCounter.NEOFORGE : "Forge";
            entries.add(new ModListEntry(
                    mod.modId(),
                    mod.name() == null ? "" : mod.name(),
                    mod.version() == null ? "" : mod.version(),
                    loader,
                    State.LOADED,
                    "",
                    container(mod.containerJar(), idsByJar)));
            listed.add(mod.modId());
        }
        for (ForeignModResolver.ForeignMod mod : foreignMods) {
            State state;
            if (loadedForeignMods.contains(mod)) {
                state = State.LOADED;
            } else if (notified.contains(mod.assessment().modId()) && installedJars.contains(mod.jar())) {
                state = State.NOT_LOADED;
            } else {
                state = State.LEFT_OUT;
            }
            entries.add(foreignEntry(mod, state, firstBlockingCode(mod), idsByJar));
            listed.add(mod.assessment().modId());
        }
        for (ForeignModResolver.ForeignMod mod : hostBuiltMods) {
            entries.add(foreignEntry(mod, State.LEFT_OUT, "PLEXUS-COMPAT-139", idsByJar));
        }
        for (StartupReport.BlockedFile file : blockedFiles) {
            // A nested jar's container says what happened; a mod the host builds itself is listed above.
            if (file.file().contains("!/") || file.code().equals("PLEXUS-COMPAT-139")) {
                continue;
            }
            entries.add(new ModListEntry(
                    file.file(),
                    file.file(),
                    "",
                    loaderOfKind(file.kind()),
                    notified.contains(file.file()) ? State.NOT_LOADED : State.LEFT_OUT,
                    file.code(),
                    ""));
        }
        for (String id : hostLeftOutMods) {
            if (listed.add(id)) {
                entries.add(new ModListEntry(
                        id, id, "", hostLoader, notified.contains(id) ? State.NOT_LOADED : State.LEFT_OUT, "", ""));
            }
        }
        return List.copyOf(entries);
    }

    private static ModListEntry foreignEntry(
            ForeignModResolver.ForeignMod mod, State state, String code, Map<Path, String> idsByJar) {
        // Left out as a Forge mod, also when the jar is for Fabric too (ADR-0051 46).
        boolean forge = state != State.LOADED && code.equals(FORGE_ON_NEOFORGE);
        return new ModListEntry(
                mod.assessment().modId(),
                mod.assessment().name(),
                mod.assessment().version().equals("?") ? "" : mod.assessment().version(),
                forge ? "Forge" : mod.assessment().loader(),
                state,
                state == State.LOADED ? "" : code,
                container(mod.containerJar(), idsByJar));
    }

    private static String firstBlockingCode(ForeignModResolver.ForeignMod mod) {
        List<String> codes = mod.assessment().blockingCodes();
        // The Forge bridge blocks every Forge mod as without a host; beside NeoForge the later 229 is the real reason.
        if (codes.contains(FORGE_ON_NEOFORGE)) {
            return FORGE_ON_NEOFORGE;
        }
        return codes.isEmpty() ? "" : codes.getFirst();
    }

    /** The ID of the mod whose jar is {@code containerJar}, else its file name; empty for none. */
    private static String container(Path containerJar, Map<Path, String> idsByJar) {
        if (containerJar == null) {
            return "";
        }
        String id = idsByJar.get(containerJar);
        return id != null ? id : String.valueOf(containerJar.getFileName());
    }

    /** The loader of a blocked file's kind ({@code FABRIC}); empty for a file that is not a loader's mod. */
    private static String loaderOfKind(String kind) {
        return switch (kind) {
            case "FABRIC", "Fabric" -> LoadedModCounter.FABRIC;
            case "QUILT", "Quilt" -> LoadedModCounter.QUILT;
            case "NEOFORGE", "NeoForge", "FML_LIBRARY" -> LoadedModCounter.NEOFORGE;
            case "FORGE", "Forge" -> "Forge";
            case "PLEXUS_NATIVE" -> "Plexus";
            default -> "";
        };
    }
}
