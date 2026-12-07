package dev.plexusmodloader.game.layer.v26_1.client;

import dev.plexusmodloader.compat.bridge.HostLayerDefinitions;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.model.geom.ModelLayerLocation;

/**
 * Forge on NeoForge (ADR-0051 decision 63): Forge's {@code ForgeHooksClient.registerLayerDefinition} puts a mod's entity
 * model layer definition in Forge's own map, which only MinecraftForge's patched {@code LayerDefinitions.createRoots}
 * reads. The host's rule redirects that {@code Map.put} here, and the definition goes to the host ({@link
 * HostLayerDefinitions}), which puts it in NeoForge's map that NeoForge's patched {@code createRoots} reads at the same
 * point. Like Forge's map, NeoForge's keeps the supplier and calls it each time the game builds its model layers.
 *
 * <p>Thread: the thread that registers.
 */
public final class ForgeLayerDefinitionHooks {

    private ForgeLayerDefinitionHooks() {}

    /**
     * In place of {@code forgeMap.put(location, supplier)}: hands the pair to the host and returns {@code null}, which
     * Forge's method drops. Forge's map stays empty.
     *
     * @throws ClassCastException when {@code location} or {@code supplier} is not what Forge's method takes
     * @throws IllegalStateException when no host is installed
     */
    public static Object put(Map<?, ?> forgeMap, Object location, Object supplier) {
        HostLayerDefinitions.register((ModelLayerLocation) location, (Supplier<?>) supplier);
        return null;
    }
}
