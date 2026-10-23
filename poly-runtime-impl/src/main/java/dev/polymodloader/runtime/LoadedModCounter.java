package dev.polymodloader.runtime;

import dev.polymodloader.game.version.layer.LoadedModCounts;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Counts the mods each loader loaded in a launch, for the title screen ({@link LoadedModCounts}).
 *
 * <p>Rule: a mod counts once by mod ID when its loader actually loads it, whether the player installed it or an
 * installed mod bundled it (a nested jar); the lists given here hold only loaded mods. IDs of loader runtimes and stand-in
 * mods never count ({@link #NOT_MODS}), even if a jar declares one.
 */
final class LoadedModCounter {

    /** Loader name of the Fabric bridge ({@code ModLoaderBridge.loaderName()}). */
    static final String FABRIC = "Fabric";

    /** Poly Mod Loader itself, the game, Java, and the loaders' own entries in their mod lists. */
    static final Set<String> NOT_MODS = Set.of("poly", "minecraft", "java", "fabricloader", "forge");

    private LoadedModCounter() {}

    /**
     * @param polyModIds IDs of the Poly mods Poly Mod Loader loads
     * @param foreignModIdsByLoader IDs of the mods each bridge loads, by the bridge's loader name; only Fabric's count
     *     (no other bridge loads mods itself)
     * @param hostModIds IDs of the mods a host loader loads itself (Forge's mods through FML, ADR-0021), empty without a
     *     host
     */
    static LoadedModCounts count(
            Collection<String> polyModIds,
            Map<String, ? extends Collection<String>> foreignModIdsByLoader,
            Collection<String> hostModIds) {
        Collection<String> fabricModIds = foreignModIdsByLoader.get(FABRIC);
        return new LoadedModCounts(
                distinctMods(polyModIds),
                distinctMods(fabricModIds == null ? Set.of() : fabricModIds),
                distinctMods(hostModIds));
    }

    private static int distinctMods(Collection<String> ids) {
        Set<String> mods = new HashSet<>(ids);
        mods.removeAll(NOT_MODS);
        return mods.size();
    }
}
