package dev.polyloader.compat.fabric.mixin;

import com.google.gson.JsonObject;
import com.llamalad7.mixinextras.MixinExtrasBootstrap;
import dev.polyloader.compat.bridge.BridgeClassTransformer;
import dev.polyloader.compat.bridge.BridgeLaunchContext;
import dev.polyloader.compat.bridge.GameClassBytes;
import dev.polyloader.compat.fabric.loader.FabricLoaderRuntime;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.FabricUtil;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.extensibility.IMixinConfig;
import org.spongepowered.asm.mixin.transformer.Config;

/**
 * Starts Mixin for the loaded Fabric mods in the order Fabric Loader 0.19.5 does ({@code FabricMixinBootstrap} and
 * {@code FabricLauncherBase.finishMixinBootstrapping}, ADR-0020):
 *
 * <ol>
 *   <li>names PolyLoader's service ({@code mixin.service}, {@code mixin.bootstrapService}) and runs {@link
 *       MixinBootstrap#init()}
 *   <li>starts MixinExtras, as Fabric Loader's bundled MixinExtras mod does from its configuration plugin
 *   <li>adds every loaded Fabric mod's configurations for this side, in load order, and marks each with the mod's
 *       ID and Mixin compatibility level ({@link FabricUtil#KEY_MOD_ID}, {@link FabricUtil#KEY_COMPATIBILITY})
 *   <li>moves Mixin to its {@code INIT} and then {@code DEFAULT} phase, which selects and prepares the
 *       configurations (and loads their plugins)
 * </ol>
 *
 * <p>Nothing starts when no loaded Fabric mod has a configuration for this side, so Mixin's process-wide state is
 * only created when it is used.
 */
public final class FabricMixinBootstrap {

    private static final Logger LOGGER = LoggerFactory.getLogger("PolyLoader");

    private FabricMixinBootstrap() {}

    /**
     * Starts Mixin for {@code context} and returns the transformer the game class loader runs, or empty when no
     * loaded Fabric mod has a Mixin configuration for this side.
     *
     * @param fabricLoaderVersion the Fabric Loader version PolyLoader stands in for
     * @param mixinExtrasVersion the MixinExtras version on PolyLoader's class path, for the log
     * @throws IllegalStateException when two mods use the same configuration name, a configuration cannot be
     *     read, or Mixin fails to start; the message names the configuration and the mod
     */
    public static Optional<BridgeClassTransformer> start(
            BridgeLaunchContext context,
            GameClassBytes classes,
            String fabricLoaderVersion,
            String mixinExtrasVersion) {
        Map<String, String> configToMod = new LinkedHashMap<>();
        Map<String, JsonObject> modJson = new LinkedHashMap<>();
        for (BridgeLaunchContext.LoadedMod mod : context.mods()) {
            if (!mod.loader().equals("Fabric")) {
                continue;
            }
            JsonObject root = FabricLoaderRuntime.readFabricModJson(mod.jar());
            if (root == null) {
                continue;
            }
            modJson.put(mod.modId(), root);
            for (MixinConfigEntry entry :
                    MixinConfigEntry.parse(root.get("mixins")).entries()) {
                if (!entry.appliesTo(context.side())) {
                    continue;
                }
                String previous = configToMod.putIfAbsent(entry.config(), mod.modId());
                if (previous != null) {
                    throw new IllegalStateException("POLY-COMPAT-134 the Mixin configuration " + entry.config()
                            + " is used by two mods, " + previous + " and " + mod.modId()
                            + "; Fabric Loader refuses this too. Remove one of them");
                }
            }
        }
        if (configToMod.isEmpty()) {
            return Optional.empty();
        }
        MixinLaunch launch = MixinLaunch.begin(classes, context.gameClassLoader(), context.side(), fabricLoaderVersion);
        System.setProperty("mixin.bootstrapService", PolyMixinServiceBootstrap.class.getName());
        System.setProperty("mixin.service", PolyMixinService.class.getName());
        MixinBootstrap.init();
        MixinExtrasBootstrap.init();
        configToMod.forEach((config, modId) -> {
            try {
                Mixins.addConfiguration(config);
            } catch (RuntimeException | LinkageError e) {
                throw new IllegalStateException(
                        "POLY-COMPAT-134 the Mixin configuration " + config + " of mod " + modId + " cannot be used: "
                                + e,
                        e);
            }
        });
        for (Config raw : Mixins.getConfigs()) {
            String modId = configToMod.get(raw.getName());
            if (modId == null) {
                continue;
            }
            IMixinConfig config = raw.getConfig();
            config.decorate(FabricUtil.KEY_MOD_ID, modId);
            config.decorate(FabricUtil.KEY_COMPATIBILITY, MixinCompatibility.of(modJson.get(modId)));
        }
        gotoPhase(MixinEnvironment.Phase.INIT);
        gotoPhase(MixinEnvironment.Phase.DEFAULT);
        if (launch.transformer == null) {
            throw new IllegalStateException("Mixin started but offered no class transformer to PolyLoader's service");
        }
        String name =
                "Mixin " + MixinBootstrap.VERSION + " (" + mixinBuild() + ") with MixinExtras " + mixinExtrasVersion;
        LOGGER.info(
                "[PolyLoader] Mixin: {} configuration(s) from {} Fabric mod(s) for {}",
                configToMod.size(),
                configToMod.values().stream().distinct().count(),
                context.side());
        return Optional.of(new MixinClassTransformer(launch.transformer, name));
    }

    /** {@code MixinEnvironment.gotoPhase} is package-private; Fabric Loader calls it the same way. */
    private static void gotoPhase(MixinEnvironment.Phase phase) {
        try {
            Method method = MixinEnvironment.class.getDeclaredMethod("gotoPhase", MixinEnvironment.Phase.class);
            method.setAccessible(true);
            method.invoke(null, phase);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            throw new IllegalStateException(
                    "POLY-COMPAT-134 Mixin failed while entering its " + phase + " phase: " + cause, cause);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("This Mixin build has no MixinEnvironment.gotoPhase(Phase)", e);
        }
    }

    private static String mixinBuild() {
        String version = MixinBootstrap.class.getPackage().getImplementationVersion();
        return version == null ? "FabricMC fork" : "FabricMC " + version;
    }
}
