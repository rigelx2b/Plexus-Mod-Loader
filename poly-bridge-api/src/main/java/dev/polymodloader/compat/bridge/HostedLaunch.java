package dev.polymodloader.compat.bridge;

import dev.polymodloader.api.stability.ApiStability;
import dev.polymodloader.api.stability.StabilityLevel;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * What the bridges learn about a host loader that patched the game and starts it (ADR-0021: MinecraftForge), when
 * mods of other loaders run in the same launch (G8).
 *
 * @param hostName the host for logs ({@link GameHost#name()}), empty when no host runs
 * @param sharedMixinConfigs the host's mods' Mixin configurations, for the bridge whose Mixin serves every loader
 * @param injectionPointReplacements injection points the host's patch moved ({@link GameHost#injectionPointReplacements()})
 * @param vanillaGameJar the game jar before the host's patch, to compare with the patched one; {@code null} without a
 *     host
 */
@ApiStability(StabilityLevel.INTERNAL)
public record HostedLaunch(
        String hostName,
        List<SharedMixinConfig> sharedMixinConfigs,
        List<InjectionPointReplacement> injectionPointReplacements,
        Path vanillaGameJar) {

    /** A launch without a host: the vanilla game. */
    public static final HostedLaunch NONE = new HostedLaunch("", List.of(), List.of(), null);

    public HostedLaunch {
        Objects.requireNonNull(hostName, "hostName");
        sharedMixinConfigs = List.copyOf(sharedMixinConfigs);
        injectionPointReplacements = List.copyOf(injectionPointReplacements);
    }

    /** Whether a host patched the game: other loaders' mods run against its classes, not vanilla's. */
    public boolean isHosted() {
        return !hostName.isEmpty();
    }
}
