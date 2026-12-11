package dev.plexusmodloader.game.layer.v26_1.client;

import dev.plexusmodloader.compat.bridge.HostItemExtensions;
import net.minecraft.world.item.Item;

/**
 * Forge on NeoForge (ADR-0051 decision 66): Forge's {@code IClientItemExtensions.of(Item)} reads {@code
 * item.getRenderPropertiesInternal()}, which only MinecraftForge's patched {@code Item} has. The host's rule redirects
 * that call here, and the extensions come from the host ({@link HostItemExtensions}), which answers them from NeoForge's
 * for the item. Forge's method keeps its own {@code instanceof} check, so a {@code null} gives Forge's default.
 *
 * <p>Thread: the thread that looks the extensions up.
 */
public final class ForgeItemExtensionHooks {

    private ForgeItemExtensionHooks() {}

    /**
     * In place of {@code item.getRenderPropertiesInternal()}: Forge's extensions for {@code item}, or {@code null}.
     *
     * @throws IllegalStateException when no host is installed
     */
    public static Object renderProperties(Item item) {
        return HostItemExtensions.of(item);
    }
}
