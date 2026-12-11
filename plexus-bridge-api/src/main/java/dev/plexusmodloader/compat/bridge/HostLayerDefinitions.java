package dev.plexusmodloader.compat.bridge;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.util.Objects;
import java.util.function.BiConsumer;

/**
 * Forge on NeoForge (ADR-0051 decision 63): where a Forge mod's entity model layer definitions go when NeoForge hosts the
 * game. Forge's {@code ForgeHooksClient.registerLayerDefinition(location, supplier)} puts the pair in Forge's own map,
 * which only MinecraftForge's patched {@code LayerDefinitions.createRoots} reads; the host's rule redirects that put to
 * the game layer, which hands the pair to the host installed here, and the host puts it in NeoForge's map of the same
 * kind ({@code ClientHooks.registerLayerDefinition}), which NeoForge's patched {@code createRoots} reads at the same
 * point.
 *
 * <p>Thread: {@link #install} before the Forge mods are constructed; {@link #register} on the thread that registers.
 */
@ApiStability(StabilityLevel.INTERNAL)
public final class HostLayerDefinitions {

    private static volatile BiConsumer<Object, Object> host;

    private HostLayerDefinitions() {}

    /** Sets where the pairs go ({@code location}, {@code supplier}), replacing an earlier host. */
    public static void install(BiConsumer<Object, Object> registration) {
        host = Objects.requireNonNull(registration, "registration");
    }

    /** Removes the host; for tests. */
    public static void uninstall() {
        host = null;
    }

    /**
     * Hands {@code location} and its {@code supplier} to the host.
     *
     * @throws IllegalStateException when no host is installed: the pair would land in Forge's map, which nothing reads
     *     here, so the definition would be lost without a word
     */
    public static void register(Object location, Object supplier) {
        BiConsumer<Object, Object> current = host;
        if (current == null) {
            throw new IllegalStateException("Forge on NeoForge: no host takes Forge's entity model layer definition "
                    + location + " (ADR-0051 63)");
        }
        current.accept(location, supplier);
    }
}
