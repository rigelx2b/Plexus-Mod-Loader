package dev.plexusmodloader.api.diagnostics;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.util.List;

/**
 * The mods a class belongs to, found from the file it was loaded from (ADR-0055 point 2).
 *
 * @param precision how sure the answer is
 * @param modIds the mods the class's file declares: one for {@link AttributionPrecision#EXACT}, several for {@link
 *     AttributionPrecision#FILE}, none for {@link AttributionPrecision#GENERATED} and {@link
 *     AttributionPrecision#UNKNOWN}. The game's own classes answer {@code minecraft}; classes of Plexus Mod Loader's
 *     runtime, version adapter, game layer and bridges answer {@code plexus} (its other jars, such as the API's, are
 *     not indexed yet)
 * @param loader the loader that runs those mods, in lower case as {@code LoadedMods.Mod.loader()} names it ({@code
 *     plexus}, {@code fabric}, {@code neoforge}, ...), {@code minecraft} for the game; empty when unknown
 * @param file the file the player installed, by name only (a nested jar as {@code container.jar!/path/inner.jar}), even
 *     when the class was read from a copy Plexus Mod Loader made of it; empty when unknown
 * @param generatedBy for {@link AttributionPrecision#GENERATED}, the name of the bridge transformer that created the
 *     class (such as {@code Mixin 0.8.7}); empty otherwise
 */
@ApiStability(StabilityLevel.PREVIEW)
public record ClassOwner(
        AttributionPrecision precision, List<String> modIds, String loader, String file, String generatedBy) {

    public ClassOwner {
        modIds = List.copyOf(modIds);
    }

    /** An owner Plexus Mod Loader cannot name. */
    public static ClassOwner unknown() {
        return new ClassOwner(AttributionPrecision.UNKNOWN, List.of(), "", "", "");
    }
}
