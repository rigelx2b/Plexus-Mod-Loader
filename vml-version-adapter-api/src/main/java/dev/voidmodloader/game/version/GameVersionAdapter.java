package dev.voidmodloader.game.version;

import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import dev.voidmodloader.api.system.SystemLookup;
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

    /** Fully qualified name of the game class whose {@code main} starts {@code target}. */
    String mainClass(GameLaunchTarget target);

    /** Transformation rules VML itself applies to this version. Filtered by side during planning. */
    List<TransformRuleDefinition> builtInTransformRules();

    /**
     * Gives the adapter's game hooks access to the active systems. Called once, after systems are
     * created and before any mod entrypoint or game code runs.
     */
    default void bindSystems(SystemLookup systems) {}

    /** Gives the adapter's game hooks a way to fire events. Called once, before any game code runs. */
    default void bindEvents(EventPublisher events) {}

    /**
     * Fully qualified name of this version's {@link dev.voidmodloader.game.version.layer.GameLayer}
     * entry class, or empty when the adapter has no game layer. The class must be in a jar on VML's
     * class path under {@code dev.voidmodloader.game.layer.}; VML adds that jar to the game class
     * loader so the layer can use game classes directly (ADR-0010).
     */
    default java.util.Optional<String> gameLayerClass() {
        return java.util.Optional.empty();
    }
}
