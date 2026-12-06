package dev.plexusmodloader.api.system.brand;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import dev.plexusmodloader.api.system.PlexusSystem;
import dev.plexusmodloader.api.system.SystemId;

/**
 * System {@code plexus:game_brand}: the mod brand the game reports about itself — shown through the
 * window title's "modded" marker, crash reports, and the server brand sent to clients.
 *
 * <ul>
 *   <li><b>Default:</b> returns {@code plexus}.
 *   <li><b>Points:</b> one, {@value #POINT}. A {@code replacesSystems} entry with or without {@code "point":
 *       "brand"} replaces it ({@code REPLACE}).
 *   <li><b>Extendable:</b> yes ({@code EXTEND}), with {@link GameBrandExtension}: extensions may observe or change
 *       the brand after the active implementation, in their fixed order.
 *   <li><b>Threading:</b> may be called from any thread, repeatedly; implementations must be
 *       stateless and fast.
 *   <li><b>Result rules:</b> 1–64 printable ASCII characters. Anything else stops the launch when
 *       Plexus Mod Loader validates the implementation ({@code PLEXUS-SYSTEM-003}).
 *   <li><b>Owned data:</b> none.
 * </ul>
 */
@ApiStability(StabilityLevel.PREVIEW)
public interface GameBrandSystem extends PlexusSystem {

    /** ID of this system. */
    SystemId ID = new SystemId("plexus:game_brand");

    /** The system's only point. */
    String POINT = "brand";

    /** The brand reported by {@code side}. */
    String brand(GameSide side);
}
