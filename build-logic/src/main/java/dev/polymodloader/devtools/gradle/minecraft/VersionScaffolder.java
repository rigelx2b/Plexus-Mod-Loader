package dev.polymodloader.devtools.gradle.minecraft;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Starts support for a new Minecraft version by copying the modules of an existing one (ADR-0011):
 * {@code poly-version-adapter-v<from>} and {@code poly-game-v<from>} become {@code …-v<to>}, with the
 * version renamed in paths, package and class names, and text, and the version is added to {@value
 * MinecraftVersions#FILE}. The copy then shows, by what no longer compiles or passes, what changed in
 * the game.
 */
public final class VersionScaffolder {

    /** Directories of build output and runs, never copied. */
    private static final Set<String> SKIPPED_DIRECTORIES = Set.of("build", ".gradle", "logs", "run", "out", "bin");

    /** Files whose text is rewritten; others are copied byte for byte. */
    private static final Set<String> TEXT_EXTENSIONS =
            Set.of("java", "kts", "json", "properties", "md", "txt", "mcmeta", "toml", "xml");

    private VersionScaffolder() {}

    /**
     * Copies the modules of {@code from} to {@code to} under {@code root} and lists {@code to} as
     * supported with {@code javaVersion}. Returns the created files.
     *
     * @throws IllegalArgumentException if {@code from} is not supported, {@code to} already is, or a
     *     target module directory exists
     */
    public static List<Path> scaffold(Path root, String from, String to, int javaVersion) {
        MinecraftVersions versions = MinecraftVersions.read(root);
        if (!versions.supported().contains(from)) {
            throw new IllegalArgumentException(
                    "Cannot copy Minecraft " + from + ": it is not in " + versions.supported());
        }
        if (versions.runnable().contains(to)) {
            throw new IllegalArgumentException("Minecraft " + to + " is already supported");
        }
        if (!to.matches("[0-9A-Za-z][0-9A-Za-z.\\-]*")) {
            throw new IllegalArgumentException("'" + to + "' is not a Minecraft version ID");
        }
        List<String[]> modules = List.of(
                new String[] {MinecraftVersions.adapterModule(from), MinecraftVersions.adapterModule(to)},
                new String[] {MinecraftVersions.gameLayerModule(from), MinecraftVersions.gameLayerModule(to)});
        for (String[] module : modules) {
            if (Files.exists(root.resolve(module[1]))) {
                throw new IllegalArgumentException(module[1] + " already exists");
            }
        }
        Renamer renamer = new Renamer(from, to);
        List<Path> created = new ArrayList<>();
        try {
            for (String[] module : modules) {
                copyModule(root.resolve(module[0]), root.resolve(module[1]), renamer, created);
            }
            addToVersionsFile(root.resolve(MinecraftVersions.FILE), to, javaVersion);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return created;
    }

    private static void copyModule(Path source, Path target, Renamer renamer, List<Path> created)
            throws IOException {
        List<Path> files;
        try (Stream<Path> walk = Files.walk(source)) {
            files = walk.filter(Files::isRegularFile)
                    .filter(file -> !skipped(source.relativize(file)))
                    .toList();
        }
        for (Path file : files) {
            String relative = source.relativize(file).toString().replace('\\', '/');
            Path destination = target.resolve(renamer.rename(relative));
            Files.createDirectories(destination.getParent());
            if (TEXT_EXTENSIONS.contains(extension(file)) || file.toString().contains("META-INF/services")
                    || file.toString().contains("META-INF\\services")) {
                String text = Files.readString(file, StandardCharsets.UTF_8);
                Files.writeString(destination, renamer.rename(text), StandardCharsets.UTF_8);
            } else {
                Files.copy(file, destination);
            }
            created.add(destination);
        }
    }

    private static boolean skipped(Path relative) {
        for (Path part : relative) {
            if (SKIPPED_DIRECTORIES.contains(part.toString())) {
                return true;
            }
        }
        return false;
    }

    private static String extension(Path file) {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1);
    }

    /** Adds {@code version} to {@code supported} and a {@code java.<version>} line, keeping comments. */
    static void addToVersionsFile(Path file, String version, int javaVersion) throws IOException {
        List<String> lines = new ArrayList<>(Files.readAllLines(file, StandardCharsets.UTF_8));
        int lastJava = -1;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.startsWith("supported=")) {
                lines.set(i, line.stripTrailing() + "," + version);
            } else if (line.startsWith("java.")) {
                lastJava = i;
            }
        }
        String javaLine = "java." + version + "=" + javaVersion;
        if (lastJava < 0) {
            lines.add(javaLine);
        } else {
            lines.add(lastJava + 1, javaLine);
        }
        Files.writeString(file, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
    }

    /**
     * Renames one version to another in text: the version ID ({@code 26.2}) and the module ID form
     * used in package, class and module names ({@code 26_2}), each only as a whole token so {@code
     * 26.2.1} and {@code 126_2} stay untouched.
     */
    static final class Renamer {

        private final Pattern version;
        private final Pattern moduleId;
        private final String toVersion;
        private final String toModuleId;

        Renamer(String from, String to) {
            this.version = Pattern.compile("(?<![\\w.])" + Pattern.quote(from) + "(?!\\.?\\d|[\\w-])");
            this.moduleId = Pattern.compile("(?<![\\d])" + Pattern.quote(MinecraftVersions.moduleId(from)) + "(?!\\d)");
            this.toVersion = to;
            this.toModuleId = MinecraftVersions.moduleId(to);
        }

        String rename(String text) {
            String renamed = version.matcher(text).replaceAll(Matcher.quoteReplacement(toVersion));
            return moduleId.matcher(renamed).replaceAll(Matcher.quoteReplacement(toModuleId));
        }
    }
}
