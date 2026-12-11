package dev.plexusmodloader.game.layer.v26_1;

import dev.plexusmodloader.compat.bridge.HostLateConstruction;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.resources.ReloadableResourceManager;

/**
 * Forge on NeoForge, ADR-0051 decision 54: the point in NeoForge's patched {@code Minecraft} constructor where
 * MinecraftForge constructs its mods. The NeoForge host's rule ({@code ForgeLateConstruction} in the Forge bridge) calls
 * a hook here right before the constructor's first call into NeoForge's {@code ClientModLoader} after the resource
 * manager is set: {@code setupModResourcePacks(PackRepository)} on NeoForge 26.1.2, {@code finish(PackRepository,
 * ReloadableResourceManager)} on NeoForge 26.1 and 26.1.1 (its beta releases, which add the mod packs there and run the
 * setup stages from the first resource reload). {@code Minecraft.instance}, its options, pack repository and resource
 * manager are set, and NeoForge's setup stages have not run. The host's deferred work constructs the Forge mods it held
 * back there ({@link HostLateConstruction}).
 *
 * <p>Thread: the render thread, in {@code Minecraft}'s constructor.
 */
public final class ForgeLateConstructionHooks {

    private ForgeLateConstructionHooks() {}

    /**
     * Runs the host's deferred construction; called before NeoForge 26.1.2 adds its mod packs to {@code repository}.
     *
     * @param repository the client's pack repository, unused
     */
    public static void beforeModResourcePacks(PackRepository repository) {
        HostLateConstruction.run();
    }

    /**
     * Runs the host's deferred construction; called before NeoForge 26.1 and 26.1.1 add their mod packs and start their
     * loading stages.
     *
     * @param repository the client's pack repository, unused
     * @param resources the client's resource manager, unused
     */
    public static void beforeModLoaderFinish(PackRepository repository, ReloadableResourceManager resources) {
        HostLateConstruction.run();
    }
}
