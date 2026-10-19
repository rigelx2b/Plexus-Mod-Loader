package dev.voidmodloader.game.version;

import dev.voidmodloader.api.runtime.GameSide;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import dev.voidmodloader.internal.transform.TransformRuleDefinition;
import java.util.List;

/**
 * Everything VML needs to know about one exact Minecraft version. All knowledge of Minecraft class,
 * method, and descriptor names stays inside adapter implementations so it cannot leak into the
 * general API (design doc §5.5, §7.7 {@code game.version}). Implementations are found with
 * {@link java.util.ServiceLoader}.
 */
@ApiStability(StabilityLevel.INTERNAL)
public interface GameVersionAdapter {

    /** Stable adapter ID for diagnostics, e.g. {@code minecraft-26.2}. */
    String adapterId();

    /** The exact Minecraft version ID this adapter supports, as found in the game jar's {@code version.json}. */
    String gameVersion();

    /** Fully qualified name of the game class whose {@code main} starts {@code side}. */
    String mainClass(GameSide side);

    /** Transformation rules VML itself applies to this version. Filtered by side during planning. */
    List<TransformRuleDefinition> builtInTransformRules();
}
