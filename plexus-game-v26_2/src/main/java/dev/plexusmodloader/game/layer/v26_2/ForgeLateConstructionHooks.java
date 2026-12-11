package dev.plexusmodloader.game.layer.v26_2;

import dev.plexusmodloader.compat.bridge.HostLateConstruction;
import net.minecraft.server.packs.repository.PackRepository;

/**
 * Forge on NeoForge, ADR-0051 decision 54: the point in NeoForge's patched {@code Minecraft} constructor where
 * MinecraftForge constructs its mods. The NeoForge host's rule ({@code ForgeLateConstruction} in the Forge bridge) calls
 * {@link #beforeModResourcePacks} right before the constructor's call of NeoForge's {@code
 * ClientModLoader.setupModResourcePacks(PackRepository)}: {@code Minecraft.instance}, its options, pack repository and
 * resource manager are set, and NeoForge's setup stages have not run. The host's deferred work constructs the Forge mods
 * it held back there ({@link HostLateConstruction}).
 *
 * <p>Thread: the render thread, in {@code Minecraft}'s constructor.
 */
public final class ForgeLateConstructionHooks {

    private ForgeLateConstructionHooks() {}

    /**
     * Runs the host's deferred construction; called before NeoForge adds its mod packs to {@code repository}.
     *
     * @param repository the client's pack repository, unused
     */
    public static void beforeModResourcePacks(PackRepository repository) {
        HostLateConstruction.run();
    }
}
