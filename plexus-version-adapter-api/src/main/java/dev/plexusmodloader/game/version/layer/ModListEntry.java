package dev.plexusmodloader.game.version.layer;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.util.Objects;

/**
 * One mod of this launch in the mod list Plexus Mod Loader shows ({@link ModListRows}) and in the notice of mods that
 * are not loaded ({@link NotLoadedModsNotice}): a mod some loader runs, or one Plexus Mod Loader found and did not run,
 * whatever loader it is for. The runtime makes one for every mod it found (ADR-0060).
 *
 * <p>Thread: any; immutable.
 *
 * @param id the mod's ID, or, for a file that is not a mod Plexus Mod Loader can read, the file name
 * @param name the mod's display name from its metadata; the ID when it has none
 * @param version the mod's version text; empty when unknown
 * @param loader the loader the mod is for: {@code Plexus}, {@code Fabric}, {@code Quilt}, {@code Forge} or {@code
 *     NeoForge}; empty when unknown
 * @param state whether it runs, and if not, whether the player is told
 * @param code the code of the first reason it does not run ({@code PLEXUS-COMPAT-224}); empty when it runs or the
 *     reason has no code
 * @param container the ID of the mod whose jar this one came bundled in; empty for a jar from the mods folder
 */
@ApiStability(StabilityLevel.INTERNAL)
public record ModListEntry(
        String id, String name, String version, String loader, State state, String code, String container) {

    /** Whether a mod runs, and when it does not, whether that is something the player has to hear about. */
    public enum State {
        /** A loader runs it. */
        LOADED,
        /**
         * It does not run, and the player put it in the mods folder: the notice names it (ADR-0060). The mod is missing
         * from the game, so the player has to know.
         */
        NOT_LOADED,
        /**
         * It does not run, as expected: it came bundled in a mod whose own row tells what happened, another build or
         * copy of it runs, or it is only for the other side (ADR-0060). Only the mod list and the log show it.
         */
        LEFT_OUT
    }

    public ModListEntry {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(loader, "loader");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(container, "container");
        if (name.isBlank()) {
            name = id;
        }
    }

    /** Whether it came bundled in another mod's jar. */
    public boolean bundled() {
        return !container.isEmpty();
    }

    /** The name and, when known, the version: {@code Mod Menu 11.0.5}. */
    public String nameAndVersion() {
        return version.isEmpty() ? name : name + " " + version;
    }
}
