package dev.polyloader.bootstrap;

import dev.polyloader.game.version.GameLaunchTarget;
import dev.polyloader.runtime.LaunchConfiguration;
import dev.polyloader.runtime.PolyRuntime;
import dev.polyloader.runtime.diagnostics.PolyLaunchException;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * JVM entry point. Reads the launch configuration from system properties, runs the PolyLoader runtime,
 * and passes all program arguments through to Minecraft unchanged.
 *
 * <table>
 *   <caption>System properties</caption>
 *   <tr><th>Property</th><th>Meaning</th></tr>
 *   <tr><td>{@code poly.launchTarget}</td><td>{@code client}, {@code dedicated_server}, or {@code game_test_server} (required)</td></tr>
 *   <tr><td>{@code poly.gameJar}</td><td>Minecraft game jar (required)</td></tr>
 *   <tr><td>{@code poly.modsDir}</td><td>mods folder (default {@code mods})</td></tr>
 *   <tr><td>{@code poly.devModJars}</td><td>extra mod jars, separated by the path separator</td></tr>
 *   <tr><td>{@code poly.transformDumpDir}</td><td>write before/after class files of transformations here</td></tr>
 *   <tr><td>{@code poly.reportDir}</td><td>directory for PolyLoader reports (default {@code .poly})</td></tr>
 *   <tr><td>{@code poly.transformCacheDir}</td><td>transformation cache (default {@code .poly/transform-cache}; {@code none} disables it)</td></tr>
 * </table>
 */
public final class PolyLauncherMain {

    private static final Logger LOGGER = LoggerFactory.getLogger("PolyLoader");

    private PolyLauncherMain() {}

    public static void main(String[] args) throws Throwable {
        LaunchConfiguration configuration;
        try {
            configuration = readConfiguration();
        } catch (IllegalArgumentException e) {
            LOGGER.error("[PolyLoader] POLY-BOOTSTRAP-003 invalid launch configuration: {}", e.getMessage());
            System.exit(2);
            return;
        }
        try {
            new PolyRuntime().launch(configuration, args);
        } catch (PolyLaunchException e) {
            LOGGER.error("[PolyLoader] {}", e.getMessage(), e.getCause());
            System.exit(1);
        }
    }

    static LaunchConfiguration readConfiguration() {
        String targetText = required("poly.launchTarget");
        GameLaunchTarget target = GameLaunchTarget.parse(targetText)
                .orElseThrow(() -> new IllegalArgumentException(
                        "poly.launchTarget must be client, dedicated_server, or game_test_server, got " + targetText));
        Path gameJar = Path.of(required("poly.gameJar"));
        if (!Files.isRegularFile(gameJar)) {
            throw new IllegalArgumentException("poly.gameJar does not exist: " + gameJar);
        }
        Path modsDirectory = Path.of(System.getProperty("poly.modsDir", "mods"));
        List<Path> devModJars = Arrays.stream(
                        System.getProperty("poly.devModJars", "").split(File.pathSeparator))
                .filter(path -> !path.isBlank())
                .map(Path::of)
                .toList();
        Optional<Path> dumpDirectory =
                Optional.ofNullable(System.getProperty("poly.transformDumpDir")).map(Path::of);
        Path reportDirectory = Path.of(System.getProperty("poly.reportDir", ".poly"));
        String cacheSetting = System.getProperty(
                "poly.transformCacheDir",
                reportDirectory.resolve("transform-cache").toString());
        Optional<Path> cacheDirectory =
                cacheSetting.equals("none") ? Optional.empty() : Optional.of(Path.of(cacheSetting));
        return new LaunchConfiguration(
                target, gameJar, modsDirectory, devModJars, dumpDirectory, reportDirectory, cacheDirectory);
    }

    private static String required(String property) {
        String value = System.getProperty(property);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("system property " + property + " is required");
        }
        return value;
    }
}
