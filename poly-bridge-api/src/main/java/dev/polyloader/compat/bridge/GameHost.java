package dev.polyloader.compat.bridge;

import dev.polyloader.api.runtime.GameSide;
import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * A foreign loader that runs its own loading code and starts the game itself, on PolyLoader's game class loader
 * (MinecraftForge: FML discovers and loads Forge mods, and Forge's launch handler starts Minecraft; ADR-0021). The
 * runtime still owns the game class loader and its transformations; the host decides what that loader holds.
 *
 * <p>Order: the runtime asks the bridge for a host ({@link ModLoaderBridge#gameHost}) after discovery, uses {@link
 * #gameJar()} instead of the vanilla jar for transformation planning, creates the game class loader with {@link
 * #resourceJars()}, calls {@link #prepare} before any game class is defined, installs {@link #classTransformer()}, and
 * finally calls {@link #launch()} instead of the game's main class.
 */
@ApiStability(StabilityLevel.INTERNAL)
public interface GameHost {

    /**
     * What the runtime needs to set up a host.
     *
     * @param launchTarget PolyLoader's launch target ID: {@code client}, {@code dedicated_server} or {@code
     *     game_test_server}
     * @param cacheDirectory where the host may keep files it downloads or builds
     */
    record Request(
            GameSide side,
            String launchTarget,
            String gameVersion,
            Path vanillaGameJar,
            Path gameDirectory,
            Path cacheDirectory,
            List<String> gameArguments,
            Consumer<String> log) {
        public Request {
            gameArguments = List.copyOf(gameArguments);
        }
    }

    /** For logs, such as {@code MinecraftForge 26.2-65.1.5}. */
    String name();

    /** The game jar to run instead of the vanilla one, such as Forge's patched jar. */
    Path gameJar();

    /**
     * Jars the game class loader exposes as resources without defining classes from them, because the loader scans
     * them and defines them as modules later (Forge's mod files).
     */
    List<Path> resourceJars();

    /**
     * Runs the loader's own setup and discovery and defines its module layers, before any game or mod class is defined.
     *
     * @param layers defines module layers in the game class loader
     * @param classes read access to the game class loader's classes
     * @throws Exception whatever the loader's code throws; the runtime stops the launch and reports it
     */
    void prepare(GameModuleLayers layers, GameClassBytes classes) throws Exception;

    /** The loader's transformation stage for game and mod classes, installed after {@link #prepare}. */
    Optional<BridgeClassTransformer> classTransformer();

    /**
     * Starts the game through the loader's launch path; returns when the game's main method returns.
     *
     * @throws Throwable whatever the game or the loader throws
     */
    void launch() throws Throwable;
}
