package dev.plexusmodloader.api.system.brand;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import dev.plexusmodloader.api.system.SystemExtension;

/**
 * Extension contract of the {@code brand} point of {@code plexus:game_brand} ({@link GameBrandSystem#POINT}): it may
 * observe the brand or change it. Declared under {@code extendsSystems} in {@code plexus.mod.json} (see {@link
 * SystemExtension}).
 *
 * <ul>
 *   <li><b>Receives:</b> the side and the brand produced by the active implementation and the extensions before this
 *       one.
 *   <li><b>Returns:</b> the brand to pass on; return {@code brand} unchanged to only observe it.
 *   <li><b>Result rules:</b> the same as {@link GameBrandSystem}: 1–64 printable ASCII characters without leading or
 *       trailing spaces. A result that breaks them, or an exception, disables this extension
 *       ({@code PLEXUS-SYSTEM-011}); the brand from before it is used.
 *   <li><b>Threading:</b> may be called from any thread, repeatedly; implementations must be thread-safe and fast.
 * </ul>
 */
@ApiStability(StabilityLevel.PREVIEW)
@FunctionalInterface
public interface GameBrandExtension extends SystemExtension {

    /**
     * Returns the brand that {@code side} reports.
     *
     * @param side the side asking for its brand
     * @param brand the brand so far
     */
    String brand(GameSide side, String brand);
}
