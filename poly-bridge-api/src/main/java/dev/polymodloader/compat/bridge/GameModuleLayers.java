package dev.polymodloader.compat.bridge;

import dev.polymodloader.api.stability.ApiStability;
import dev.polymodloader.api.stability.StabilityLevel;
import java.lang.module.Configuration;
import java.util.List;

/**
 * Defines JPMS module layers whose modules belong to the game class loader (ADR-0021), for a loader whose code and
 * mods expect modules (Forge). The game class loader stays the one owner of every class it defines.
 */
@ApiStability(StabilityLevel.INTERNAL)
public interface GameModuleLayers {

    /**
     * Defines {@code configuration}'s modules in the game class loader.
     *
     * <p>Call it before any class of those modules' packages is loaded; the layer's classes are found by package
     * from then on.
     *
     * @param parents the parent layers, such as the boot layer or a layer defined earlier
     * @param transformed whether the classes go through Poly Mod Loader's transformer and the bridges' stages (game and
     *     mod classes) or are defined as they are (a loader's own code)
     * @return the layer's controller, for adding reads, exports and opens the descriptors do not declare
     * @throws java.lang.LayerInstantiationException when the JDK refuses the layer
     */
    ModuleLayer.Controller define(Configuration configuration, List<ModuleLayer> parents, boolean transformed);
}
