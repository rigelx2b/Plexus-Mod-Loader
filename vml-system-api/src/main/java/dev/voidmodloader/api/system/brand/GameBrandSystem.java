package dev.voidmodloader.api.system.brand;

import dev.voidmodloader.api.runtime.GameSide;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import dev.voidmodloader.api.system.SystemId;
import dev.voidmodloader.api.system.VmlSystem;

/**
 * System {@code vml:game_brand}: the mod brand the game reports about itself — shown through the
 * window title's "modded" marker, crash reports, and the server brand sent to clients.
 *
 * <ul>
 *   <li><b>Default:</b> returns {@code vml}.
 *   <li><b>Replaceable:</b> yes, as a whole ({@code REPLACE}); there is no extension point.
 *   <li><b>Threading:</b> may be called from any thread, repeatedly; implementations must be
 *       stateless and fast.
 *   <li><b>Result rules:</b> 1–64 printable ASCII characters. Anything else stops the launch when
 *       VML validates the implementation ({@code VML-SYSTEM-003}).
 *   <li><b>Owned data:</b> none.
 * </ul>
 */
@ApiStability(StabilityLevel.PREVIEW)
public interface GameBrandSystem extends VmlSystem {

    /** ID of this system. */
    SystemId ID = new SystemId("vml:game_brand");

    /** The brand reported by {@code side}. */
    String brand(GameSide side);
}
