package dev.plexusmodloader.compat.forge.fml;

import dev.plexusmodloader.compat.bridge.HostLayerDefinitions;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Forge on NeoForge, ADR-0051 decision 63: installs the host of {@link HostLayerDefinitions} in a client game, which puts
 * each entity model layer definition a Forge mod registers with Forge's {@code ForgeHooksClient.registerLayerDefinition}
 * in NeoForge's map of the same kind with NeoForge's public {@code ClientHooks.registerLayerDefinition(ModelLayerLocation,
 * Supplier)}. Both loaders' patched {@code LayerDefinitions.createRoots} read their map at the same point, and both
 * maps keep the supplier until then.
 *
 * <p>Classes are found by name in the game class loader and used through {@link MethodHandles#publicLookup()}.
 *
 * <p>Thread: {@link #install} on FML's construct stage, before the Forge mod is constructed.
 */
final class ForgeLayerDefinitions {

    static final String NEOFORGE_HOOKS = "net.neoforged.neoforge.client.ClientHooks";
    static final String LOCATION = "net.minecraft.client.model.geom.ModelLayerLocation";

    private static boolean installed;

    private ForgeLayerDefinitions() {}

    /**
     * Installs the host once. When NeoForge's method is not found the reason is logged and no host is installed, so the
     * game layer's hook fails at the first definition a Forge mod registers instead of dropping it.
     */
    static synchronized void install(ClassLoader game, Consumer<String> log) {
        if (installed) {
            return;
        }
        installed = true;
        MethodHandle register;
        try {
            Class<?> hooks = Class.forName(NEOFORGE_HOOKS, false, game);
            Class<?> location = Class.forName(LOCATION, false, game);
            register = MethodHandles.publicLookup()
                    .findStatic(
                            hooks,
                            "registerLayerDefinition",
                            MethodType.methodType(void.class, location, Supplier.class))
                    .asType(MethodType.methodType(void.class, Object.class, Object.class));
        } catch (ReflectiveOperationException | RuntimeException e) {
            log.accept(
                    "Forge on NeoForge: NeoForge's entity model layer definitions cannot be reached in this release ("
                            + e + "); a Forge mod that registers one fails (ADR-0051 63)");
            return;
        }
        HostLayerDefinitions.install((location, supplier) -> {
            try {
                register.invokeExact(location, supplier);
            } catch (RuntimeException | Error e) {
                throw e;
            } catch (Throwable e) {
                throw new IllegalStateException(e);
            }
        });
        log.accept("Forge on NeoForge: Forge's entity model layer definitions go to NeoForge's (experimental, ADR-0051"
                + " 63)");
    }
}
