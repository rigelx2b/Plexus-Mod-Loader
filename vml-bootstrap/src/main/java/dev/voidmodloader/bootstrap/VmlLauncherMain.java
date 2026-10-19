package dev.voidmodloader.bootstrap;

import dev.voidmodloader.game.version.GameLaunchTarget;
import dev.voidmodloader.runtime.LaunchConfiguration;
import dev.voidmodloader.runtime.VmlRuntime;
import dev.voidmodloader.runtime.diagnostics.VmlLaunchException;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * JVM entry point. Reads the launch configuration from system properties, runs the VML runtime,
 * and passes all program arguments through to Minecraft unchanged.
 *
 * <table>
 *   <caption>System properties</caption>
 *   <tr><th>Property</th><th>Meaning</th></tr>
 *   <tr><td>{@code vml.launchTarget}</td><td>{@code client}, {@code dedicated_server}, or {@code game_test_server} (required)</td></tr>
 *   <tr><td>{@code vml.gameJar}</td><td>Minecraft game jar (required)</td></tr>
 *   <tr><td>{@code vml.modsDir}</td><td>mods folder (default {@code mods})</td></tr>
 *   <tr><td>{@code vml.devModJars}</td><td>extra mod jars, separated by the path separator</td></tr>
 *   <tr><td>{@code vml.transformDumpDir}</td><td>write before/after class files of transformations here</td></tr>
 *   <tr><td>{@code vml.reportDir}</td><td>directory for VML reports (default {@code .vml})</td></tr>
 *   <tr><td>{@code vml.transformCacheDir}</td><td>transformation cache (default {@code .vml/transform-cache}; {@code none} disables it)</td></tr>
 * </table>
 */
public final class VmlLauncherMain {

    private static final Logger LOGGER = LoggerFactory.getLogger("VML");

    private VmlLauncherMain() {}

    public static void main(String[] args) throws Throwable {
        LaunchConfiguration configuration;
        try {
            configuration = readConfiguration();
        } catch (IllegalArgumentException e) {
            LOGGER.error("[VML] VML-BOOTSTRAP-003 invalid launch configuration: {}", e.getMessage());
            System.exit(2);
            return;
        }
        try {
            new VmlRuntime().launch(configuration, args);
        } catch (VmlLaunchException e) {
            LOGGER.error("[VML] {}", e.getMessage(), e.getCause());
            System.exit(1);
        }
    }

    static LaunchConfiguration readConfiguration() {
        String targetText = required("vml.launchTarget");
        GameLaunchTarget target = GameLaunchTarget.parse(targetText)
                .orElseThrow(() -> new IllegalArgumentException(
                        "vml.launchTarget must be client, dedicated_server, or game_test_server, got " + targetText));
        Path gameJar = Path.of(required("vml.gameJar"));
        if (!Files.isRegularFile(gameJar)) {
            throw new IllegalArgumentException("vml.gameJar does not exist: " + gameJar);
        }
        Path modsDirectory = Path.of(System.getProperty("vml.modsDir", "mods"));
        List<Path> devModJars = Arrays.stream(
                        System.getProperty("vml.devModJars", "").split(File.pathSeparator))
                .filter(path -> !path.isBlank())
                .map(Path::of)
                .toList();
        Optional<Path> dumpDirectory =
                Optional.ofNullable(System.getProperty("vml.transformDumpDir")).map(Path::of);
        Path reportDirectory = Path.of(System.getProperty("vml.reportDir", ".vml"));
        String cacheSetting = System.getProperty(
                "vml.transformCacheDir",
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
