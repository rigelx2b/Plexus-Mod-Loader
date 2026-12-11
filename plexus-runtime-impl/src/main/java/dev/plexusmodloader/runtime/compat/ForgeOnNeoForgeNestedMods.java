package dev.plexusmodloader.runtime.compat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarInputStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Forge on NeoForge (ADR-0051 60): the Forge mods that Forge mods nest with Forge's jar-in-jar. MinecraftForge loads a
 * nested jar with its own {@code mods.toml} as a mod (Cherished Worlds nests SpectreLib); NeoForge's FML would load it
 * as a library and never construct it. Each such jar ({@link ForgeOnNeoForgeJarInJar#isForgeMod}) is extracted here and
 * handed over as a Forge mod of its own, with all the checks of the others; the host takes FML's own copy of it for the
 * same mod, which FML's jar-in-jar selection then drops for the one handed over.
 *
 * <p>A nested mod runs only with a jar that nests it, and a jar runs only with the mods it nests ({@link Expansion#coupled}). A
 * jar is left out when its nested mod declares a mod ID another jar of the launch declares too, as two mod files of one
 * ID would stop FML.
 *
 * <p>Thread: not thread-safe; one expansion per launch.
 */
public final class ForgeOnNeoForgeNestedMods {

    private static final Pattern TABLE = Pattern.compile("^\\s*\\[\\[?([^\\]]+)\\]\\]?");
    private static final Pattern MOD_ID = Pattern.compile("^\\s*modId\\s*=\\s*[\"']([^\"']+)[\"']");

    /**
     * The jars to check: the Forge mods and the nested mods extracted from them.
     *
     * @param jars the Forge mods given, then each nested mod once
     * @param parents each nested mod, to the jars that nest it
     * @param leftOut the jars whose nested mods cannot be handed over, with why
     */
    public record Expansion(List<Path> jars, Map<Path, Set<Path>> parents, Map<Path, List<String>> leftOut) {
        public Expansion {
            jars = List.copyOf(jars);
            parents = Map.copyOf(parents);
            leftOut = Map.copyOf(leftOut);
        }

        /** No nested mods: {@code jars} as given. */
        public static Expansion none(List<Path> jars) {
            return new Expansion(jars, Map.of(), Map.of());
        }

        /**
         * What {@code runnable} must lose so that every nested mod in it runs with a jar that nests it, and every jar in
         * it with the mods it nests; empty when it is already so.
         */
        public Map<Path, List<String>> coupled(List<Path> runnable) {
            Map<Path, List<String>> out = new LinkedHashMap<>();
            parents.forEach((nested, nesting) -> {
                if (!runnable.contains(nested)) {
                    for (Path parent : nesting) {
                        if (runnable.contains(parent)) {
                            out.put(
                                    parent,
                                    List.of(ForgeOnNeoForgeJarInJar.METADATA + " (" + nested.getFileName()
                                            + ", a Forge mod it nests, is left out)"));
                        }
                    }
                } else if (nesting.stream().noneMatch(runnable::contains)) {
                    out.put(nested, List.of("nested in " + names(nesting) + ", which is left out"));
                }
            });
            return out;
        }
    }

    private ForgeOnNeoForgeNestedMods() {}

    /**
     * The Forge mods {@code forgeJars} nest, extracted to {@code directory} by content.
     *
     * @param otherModJars the launch's other mod jars (NeoForge's), whose mod IDs a nested mod must not declare
     */
    public static Expansion expand(List<Path> forgeJars, List<Path> otherModJars, Path directory) {
        Map<Path, Set<String>> declared = new LinkedHashMap<>();
        for (Path jar : forgeJars) {
            declared.put(jar, declaredMods(jar));
        }
        for (Path jar : otherModJars) {
            declared.put(jar, declaredMods(jar));
        }
        List<Path> jars = new ArrayList<>(forgeJars);
        Map<Path, Set<Path>> parents = new LinkedHashMap<>();
        Map<Path, List<String>> leftOut = new LinkedHashMap<>();
        for (Path parent : forgeJars) {
            List<String> reasons = new ArrayList<>();
            List<Path> extracted = new ArrayList<>();
            try (JarFile file = new JarFile(parent.toFile())) {
                for (ForgeOnNeoForgeJarInJar.Nested library : ForgeOnNeoForgeJarInJar.nested(file)) {
                    JarEntry entry = file.getJarEntry(library.path());
                    if (entry == null) {
                        continue;
                    }
                    byte[] bytes;
                    try (InputStream input = file.getInputStream(entry)) {
                        bytes = input.readAllBytes();
                    }
                    if (!ForgeOnNeoForgeJarInJar.isForgeMod(bytes)) {
                        continue;
                    }
                    Path copy = store(directory, bytes, library.path());
                    Set<String> ids = declaredMods(bytes);
                    for (Map.Entry<Path, Set<String>> other : declared.entrySet()) {
                        if (!other.getKey().equals(copy) && !other.getKey().equals(parent)) {
                            for (String id : ids) {
                                if (other.getValue().contains(id)) {
                                    reasons.add(ForgeOnNeoForgeJarInJar.METADATA + " (" + library.path()
                                            + " declares the mod " + id + ", which "
                                            + other.getKey().getFileName()
                                            + " declares too)");
                                }
                            }
                        }
                    }
                    if (ids.isEmpty()) {
                        reasons.add(ForgeOnNeoForgeJarInJar.METADATA + " (" + library.path() + " declares no mod)");
                    }
                    extracted.add(copy);
                    declared.putIfAbsent(copy, ids);
                }
            } catch (IOException e) {
                leftOut.put(
                        parent,
                        List.of(ForgeOnNeoForgeJarInJar.METADATA + " (its nested Forge mods cannot be read: " + e
                                + ")"));
                continue;
            }
            if (!reasons.isEmpty()) {
                leftOut.put(parent, List.copyOf(reasons));
                continue;
            }
            for (Path copy : extracted) {
                if (!jars.contains(copy)) {
                    jars.add(copy);
                }
                parents.computeIfAbsent(copy, key -> new LinkedHashSet<>()).add(parent);
            }
        }
        return new Expansion(jars, parents, leftOut);
    }

    /** The mod IDs of the {@code [[mods]]} tables of {@code jar}'s {@code META-INF/mods.toml} or {@code neoforge.mods.toml}. */
    static Set<String> declaredMods(Path jar) {
        try (JarFile file = new JarFile(jar.toFile())) {
            Set<String> ids = new LinkedHashSet<>();
            for (String name : List.of("META-INF/mods.toml", "META-INF/neoforge.mods.toml")) {
                JarEntry entry = file.getJarEntry(name);
                if (entry != null) {
                    try (InputStream input = file.getInputStream(entry)) {
                        ids.addAll(modIds(new String(input.readAllBytes(), StandardCharsets.UTF_8)));
                    }
                }
            }
            return ids;
        } catch (IOException e) {
            return Set.of();
        }
    }

    private static Set<String> declaredMods(byte[] jar) throws IOException {
        Set<String> ids = new LinkedHashSet<>();
        try (JarInputStream input = new JarInputStream(new ByteArrayInputStream(jar))) {
            for (JarEntry entry = input.getNextJarEntry(); entry != null; entry = input.getNextJarEntry()) {
                if (entry.getName().equals("META-INF/mods.toml")
                        || entry.getName().equals("META-INF/neoforge.mods.toml")) {
                    ids.addAll(modIds(new String(input.readAllBytes(), StandardCharsets.UTF_8)));
                }
            }
        }
        return ids;
    }

    /** The {@code modId} keys of the {@code [[mods]]} tables of a {@code mods.toml}, not those of its dependencies. */
    static Set<String> modIds(String toml) {
        Set<String> ids = new LinkedHashSet<>();
        boolean inMods = false;
        for (String line : toml.split("\\R")) {
            Matcher table = TABLE.matcher(line);
            if (table.find()) {
                inMods = table.group(1).trim().equals("mods");
                continue;
            }
            Matcher id = MOD_ID.matcher(line);
            if (inMods && id.find()) {
                ids.add(id.group(1));
            }
        }
        return ids;
    }

    /** Writes {@code bytes} to {@code <directory>/<hash prefix>/<name>} unless it is already there. */
    private static Path store(Path directory, byte[] bytes, String entryName) throws IOException {
        String name = entryName.substring(entryName.lastIndexOf('/') + 1);
        // No leading dot: "." and ".." would name a directory instead of a file in the hash folder.
        if (!name.matches("[A-Za-z0-9_+-][A-Za-z0-9._+-]*")) {
            name = "nested.jar";
        }
        Path target = directory.resolve(sha256(bytes).substring(0, 16)).resolve(name);
        if (Files.isRegularFile(target) && Files.size(target) == bytes.length) {
            return target;
        }
        Files.createDirectories(target.getParent());
        Path partial = Files.createTempFile(target.getParent(), name, ".partial");
        Files.write(partial, bytes);
        Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        return target;
    }

    private static String names(Set<Path> jars) {
        return String.join(
                ", ", jars.stream().map(jar -> jar.getFileName().toString()).toList());
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every Java runtime", e);
        }
    }
}
