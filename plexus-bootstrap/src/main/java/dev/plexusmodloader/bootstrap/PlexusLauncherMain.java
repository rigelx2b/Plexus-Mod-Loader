package dev.plexusmodloader.bootstrap;

import dev.plexusmodloader.game.version.GameLaunchTarget;
import dev.plexusmodloader.runtime.LaunchConfiguration;
import dev.plexusmodloader.runtime.PlexusRuntime;
import dev.plexusmodloader.runtime.diagnostics.PlexusLaunchException;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * JVM entry point. Reads the launch configuration from system properties, runs the Plexus Mod Loader runtime,
 * and passes all program arguments through to Minecraft unchanged.
 *
 * <table>
 *   <caption>System properties</caption>
 *   <tr><th>Property</th><th>Meaning</th></tr>
 *   <tr><td>{@code plexus.launchTarget}</td><td>{@code client}, {@code dedicated_server}, or {@code game_test_server} (required)</td></tr>
 *   <tr><td>{@code plexus.gameJar}</td><td>Minecraft game jar; without it, the one class path jar with a
 *       {@code version.json} (how the Minecraft Launcher starts an installed Plexus Mod Loader profile)</td></tr>
 *   <tr><td>{@code plexus.modsDir}</td><td>mods folder (default {@code mods})</td></tr>
 *   <tr><td>{@code plexus.devModJars}</td><td>extra mod jars, separated by the path separator</td></tr>
 *   <tr><td>{@code plexus.transformDumpDir}</td><td>write before/after class files of transformations here</td></tr>
 *   <tr><td>{@code plexus.reportDir}</td><td>directory for Plexus Mod Loader reports (default {@code .plexus})</td></tr>
 *   <tr><td>{@code plexus.transformCacheDir}</td><td>transformation cache (default {@code .plexus/transform-cache}; {@code none} disables it)</td></tr>
 *   <tr><td>{@code plexus.transformCacheMaxMegabytes}</td><td>transformation cache size limit (default 256); least recently used entries are removed beyond it</td></tr>
 * </table>
 */
public final class PlexusLauncherMain {

    private static final Logger LOGGER = LoggerFactory.getLogger("Plexus Mod Loader");

    private PlexusLauncherMain() {}

    public static void main(String[] args) throws Throwable {
        LaunchConfiguration configuration;
        try {
            configuration = readConfiguration();
        } catch (IllegalArgumentException e) {
            LOGGER.error("[Plexus Mod Loader] PLEXUS-BOOTSTRAP-003 invalid launch configuration: {}", e.getMessage());
            System.exit(2);
            return;
        }
        PlexusRuntime runtime = new PlexusRuntime();
        try {
            runtime.launch(configuration, args);
        } catch (PlexusLaunchException e) {
            LOGGER.error("[Plexus Mod Loader] {}{}", e.getMessage(), modsOnStack(runtime, e.getCause()), e.getCause());
            System.exit(1);
        } catch (Throwable e) {
            // The game's main method failed. Threads that mods started (executors that are not daemons) would keep
            // the process running without a game, so it ends here.
            LOGGER.error(
                    "[Plexus Mod Loader] PLEXUS-BOOTSTRAP-007 the game stopped with an error; exiting{}",
                    modsOnStack(runtime, e),
                    e);
            System.exit(1);
        }
    }

    /**
     * The mods on {@code error}'s stack as a line to append to its report (ADR-0055 point 5), or nothing when there is no
     * error or the launch stopped before the attribution index was built.
     */
    static String modsOnStack(PlexusRuntime runtime, Throwable error) {
        if (error == null) {
            return "";
        }
        return runtime.attribution()
                .map(attribution -> System.lineSeparator() + "  " + attribution.describe(error))
                .orElse("");
    }

    static LaunchConfiguration readConfiguration() {
        String targetText = required("plexus.launchTarget");
        GameLaunchTarget target = GameLaunchTarget.parse(targetText)
                .orElseThrow(() -> new IllegalArgumentException(
                        "plexus.launchTarget must be client, dedicated_server, or game_test_server, got "
                                + targetText));
        String gameJarSetting = System.getProperty("plexus.gameJar");
        Path gameJar = gameJarSetting == null || gameJarSetting.isBlank()
                ? ClassPathGameJarLocator.locate(System.getProperty("java.class.path", ""))
                : Path.of(gameJarSetting);
        if (!Files.isRegularFile(gameJar)) {
            throw new IllegalArgumentException("plexus.gameJar does not exist: " + gameJar);
        }
        Path modsDirectory = Path.of(System.getProperty("plexus.modsDir", "mods"));
        List<Path> devModJars = Arrays.stream(
                        System.getProperty("plexus.devModJars", "").split(File.pathSeparator))
                .filter(path -> !path.isBlank())
                .map(Path::of)
                .toList();
        Optional<Path> dumpDirectory = Optional.ofNullable(System.getProperty("plexus.transformDumpDir"))
                .map(Path::of);
        Path reportDirectory = Path.of(System.getProperty("plexus.reportDir", ".plexus"));
        String cacheSetting = System.getProperty(
                "plexus.transformCacheDir",
                reportDirectory.resolve("transform-cache").toString());
        Optional<Path> cacheDirectory =
                cacheSetting.equals("none") ? Optional.empty() : Optional.of(Path.of(cacheSetting));
        long cacheMaxBytes = cacheMaxMegabytes() * 1024 * 1024;
        return new LaunchConfiguration(
                target,
                gameJar,
                modsDirectory,
                devModJars,
                dumpDirectory,
                reportDirectory,
                cacheDirectory,
                cacheMaxBytes,
                SystemClassPathAgent.systemClassPath(),
                SystemClassPathAgent.jdkModuleAccess());
    }

    private static long cacheMaxMegabytes() {
        String text = System.getProperty("plexus.transformCacheMaxMegabytes");
        if (text == null) {
            return LaunchConfiguration.DEFAULT_TRANSFORM_CACHE_MAX_BYTES / (1024 * 1024);
        }
        try {
            long megabytes = Long.parseLong(text.strip());
            if (megabytes > 0 && megabytes <= Long.MAX_VALUE / (1024 * 1024)) {
                return megabytes;
            }
        } catch (NumberFormatException ignored) {
            // Reported below with the same message as an out-of-range number.
        }
        throw new IllegalArgumentException(
                "plexus.transformCacheMaxMegabytes must be a positive whole number of megabytes, got " + text);
    }

    private static String required(String property) {
        String value = System.getProperty(property);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("system property " + property + " is required");
        }
        return value;
    }
}
