package dev.voidmodloader.api.lifecycle;

import dev.voidmodloader.api.runtime.GameSide;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/**
 * Information VML hands to a mod entrypoint about the mod being initialised and the process it runs
 * in. Implementations are provided by VML; mods do not implement this interface.
 */
@ApiStability(StabilityLevel.PREVIEW)
public interface ModContext {
    /** The mod ID declared in {@code void.mod.json}, for example {@code minimal_native_mod}. */
    String modId();

    /** The mod version declared in {@code void.mod.json}. */
    String modVersion();

    /** Whether this process is a client or a dedicated server. */
    GameSide side();
}
