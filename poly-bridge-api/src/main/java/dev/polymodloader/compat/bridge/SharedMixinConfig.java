package dev.polymodloader.compat.bridge;

import dev.polymodloader.api.stability.ApiStability;
import dev.polymodloader.api.stability.StabilityLevel;
import java.util.Objects;

/**
 * A Mixin configuration of a mod that another loader runs (a Forge mod's {@code MixinConfigs}), applied by the one
 * Mixin that serves every loader in a launch where several loaders' mods use Mixin (ADR-0021 G8). A class loader can
 * hold only one Mixin, so the bridge whose Mixin runs ({@link BridgeLaunchContext#sharedMixinConfigs()}) adds these
 * next to its own mods' configurations.
 *
 * @param loaderName the loader that runs the mod, such as {@code MinecraftForge}
 * @param modId the mod's ID, or the jar's file name when the jar declares none
 * @param config the configuration's resource name, such as {@code example.mixins.json}
 */
@ApiStability(StabilityLevel.INTERNAL)
public record SharedMixinConfig(String loaderName, String modId, String config) {

    public SharedMixinConfig {
        Objects.requireNonNull(loaderName, "loaderName");
        Objects.requireNonNull(modId, "modId");
        Objects.requireNonNull(config, "config");
    }
}
