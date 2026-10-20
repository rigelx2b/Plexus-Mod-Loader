package dev.polyloader.devtools.gradle.minecraft;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.gradle.api.GradleException;
import org.gradle.api.Project;

/**
 * The Minecraft versions a PolyLoader build supports, read from {@code gradle/minecraft-versions.properties}
 * (ADR-0011): the list, the default version, and the Java version each one runs on. Version modules
 * are named {@code poly-version-adapter-v<id>} and {@code poly-game-v<id>} with {@link #moduleId}.
 *
 * @param supported supported versions, oldest first
 * @param defaultVersion the version used when a build does not pick one
 * @param javaVersions Java feature version per supported version
 */
public record MinecraftVersions(List<String> supported, String defaultVersion, Map<String, Integer> javaVersions) {

    /** The file, relative to the repository root. */
    public static final String FILE = "gradle/minecraft-versions.properties";

    /** Gradle property that picks the version for one build, e.g. {@code -PpolyMinecraft=26.2}. */
    public static final String SELECT_PROPERTY = "polyMinecraft";

    private static final String GAME_LAYER_PREFIX = "poly-game-v";
    private static final String ADAPTER_PREFIX = "poly-version-adapter-v";

    public MinecraftVersions {
        supported = List.copyOf(supported);
        javaVersions = Map.copyOf(javaVersions);
        if (supported.isEmpty()) {
            throw new IllegalArgumentException("'supported' lists no Minecraft version");
        }
        if (!supported.contains(defaultVersion)) {
            throw new IllegalArgumentException(
                    "'default' is " + defaultVersion + ", which is not in 'supported' " + supported);
        }
        for (String version : supported) {
            if (!javaVersions.containsKey(version)) {
                throw new IllegalArgumentException("'java." + version + "' is missing");
            }
        }
    }

    /** Reads {@code properties} in the format of {@value #FILE}. */
    public static MinecraftVersions parse(Properties properties) {
        List<String> supported = Arrays.stream(properties.getProperty("supported", "").split(","))
                .map(String::strip)
                .filter(version -> !version.isEmpty())
                .toList();
        Map<String, Integer> java = supported.stream()
                .filter(version -> properties.getProperty("java." + version) != null)
                .collect(Collectors.toMap(
                        Function.identity(),
                        version -> Integer.parseInt(properties.getProperty("java." + version).strip())));
        return new MinecraftVersions(supported, properties.getProperty("default", "").strip(), java);
    }

    /** Reads the file from {@code repositoryRoot}. */
    public static MinecraftVersions read(Path repositoryRoot) {
        Path file = repositoryRoot.resolve(FILE);
        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(file)) {
            properties.load(input);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
        try {
            return parse(properties);
        } catch (IllegalArgumentException e) {
            throw new GradleException(file + ": " + e.getMessage(), e);
        }
    }

    /** The versions this plugin was built with, for mod projects outside the PolyLoader repository. */
    public static MinecraftVersions bundled() {
        Properties properties = new Properties();
        try (InputStream input = MinecraftVersions.class.getResourceAsStream("minecraft-versions.properties")) {
            if (input == null) {
                throw new IllegalStateException("minecraft-versions.properties is missing from the PolyLoader Gradle plugin");
            }
            properties.load(input);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return parse(properties);
    }

    /** The versions of the repository {@code project} belongs to. */
    public static MinecraftVersions of(Project project) {
        return read(project.getRootDir().toPath());
    }

    /** The module ID of {@code version}: {@code 26.2} becomes {@code 26_2}. */
    public static String moduleId(String version) {
        return version.replace('.', '_').replace('-', '_');
    }

    /** The game layer module of {@code version}, e.g. {@code poly-game-v26_2}. */
    public static String gameLayerModule(String version) {
        return GAME_LAYER_PREFIX + moduleId(version);
    }

    /** The version adapter module of {@code version}, e.g. {@code poly-version-adapter-v26_2}. */
    public static String adapterModule(String version) {
        return ADAPTER_PREFIX + moduleId(version);
    }

    /** The game layer entry class of {@code version}, by the naming the version modules follow. */
    public static String gameLayerClass(String version) {
        String id = moduleId(version);
        return "dev.polyloader.game.layer.v" + id + ".GameLayer" + id;
    }

    /** The Java feature version {@code version} runs on. */
    public int javaVersion(String version) {
        Integer java = javaVersions.get(version);
        if (java == null) {
            throw unsupported(version);
        }
        return java;
    }

    /** The version picked with {@value #SELECT_PROPERTY}, or the default. */
    public String selected(Project project) {
        Object picked = project.findProperty(SELECT_PROPERTY);
        if (picked == null) {
            return defaultVersion;
        }
        String version = picked.toString().strip();
        if (!supported.contains(version)) {
            throw unsupported(version);
        }
        return version;
    }

    /**
     * The version a version module ({@code poly-game-v<id>} or {@code poly-version-adapter-v<id>}) is
     * for, found from its name.
     */
    public String ofModule(Project project) {
        return versionOfModule(project.getName())
                .orElseThrow(() -> new GradleException(project.getPath()
                        + " is not named after a supported Minecraft version (" + GAME_LAYER_PREFIX + "<id> or "
                        + ADAPTER_PREFIX + "<id> with <id> one of " + supported.stream()
                                .map(MinecraftVersions::moduleId)
                                .toList()
                        + ")"));
    }

    Optional<String> versionOfModule(String moduleName) {
        String id;
        if (moduleName.startsWith(GAME_LAYER_PREFIX)) {
            id = moduleName.substring(GAME_LAYER_PREFIX.length());
        } else if (moduleName.startsWith(ADAPTER_PREFIX)) {
            id = moduleName.substring(ADAPTER_PREFIX.length());
        } else {
            return Optional.empty();
        }
        return supported.stream()
                .filter(version -> moduleId(version).equals(id))
                .findFirst();
    }

    private GradleException unsupported(String version) {
        return new GradleException("Minecraft " + version + " is not supported by this PolyLoader build; supported: "
                + supported + " (" + FILE + ")");
    }
}
