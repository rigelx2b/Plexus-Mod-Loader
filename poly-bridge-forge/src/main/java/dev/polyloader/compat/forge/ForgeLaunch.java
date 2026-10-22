package dev.polyloader.compat.forge;

import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;
import dev.polyloader.compat.bridge.BridgeClassTransformer;
import dev.polyloader.compat.bridge.GameClassBytes;
import dev.polyloader.compat.bridge.GameModuleLayers;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/**
 * FML set up by PolyLoader's implementation of ModLauncher's contracts (ADR-0021), ready to start the game. The
 * implementation runs inside the boot layer's {@code cpw.mods.modlauncher} module ({@code PolyModLauncher}, built from
 * the {@code forgeHost} source set); this side and that one meet only through this interface, JDK types and the bridge
 * API, which both see from PolyLoader's class path.
 */
@ApiStability(StabilityLevel.INTERNAL)
public interface ForgeLaunch {

    /**
     * What {@code PolyModLauncher.start} needs.
     *
     * @param launchTarget Forge's launch handler: {@code forge_server}, {@code forge_client}, or PolyLoader's {@code
     *     polyloader_server_gametest}
     * @param minecraftVersion the game version, ModLauncher's {@code --version}
     * @param modJars the Forge mods PolyLoader found and FML will accept; those that provide a ModLauncher or FML
     *     service go to the SERVICE layer, in place of FML's own scan of the mods folder
     * @param bootLayer the layer with FML's loader libraries and the {@code cpw.mods.modlauncher} module
     * @param layers defines the SERVICE, PLUGIN and GAME layers in the game class loader
     * @param classes the game class loader's classes, for launch plugins that read other classes
     */
    record Request(
            String launchTarget,
            String minecraftVersion,
            Path gameDirectory,
            List<String> gameArguments,
            List<Path> modJars,
            ModuleLayer bootLayer,
            GameModuleLayers layers,
            GameClassBytes classes,
            Consumer<String> log) {
        public Request {
            gameArguments = List.copyOf(gameArguments);
            modJars = List.copyOf(modJars);
        }
    }

    /** The GAME layer: Minecraft, Forge, FML's game libraries and the Forge mods FML found. */
    ModuleLayer gameLayer();

    /** ModLauncher's class transformation: launch plugins (access transformers, …) and transformation services. */
    BridgeClassTransformer classTransformer();

    /** Runs Forge's launch handler, which starts Minecraft from the GAME layer. */
    void launch() throws Throwable;
}
