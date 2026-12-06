package dev.plexusmodloader.runtime.compat;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.runtime.discovery.ForeignModResolver.ForeignMod;
import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Finds the classes of a mod's nested mods that are not loaded and that the mod's entrypoints use (ADR-0048, 2026-12-05
 * decision 1). Starting from each entrypoint class, it follows the class references in the constant pools of the mod's
 * own classes, staying inside the mod's jar; a reference to a class that only a jar that is not loaded holds is a use.
 * Such a mod would stop with {@code NoClassDefFoundError} when its entrypoint runs, so {@link CrossLoaderModResolver}
 * blocks it with {@code PLEXUS-COMPAT-146}.
 *
 * <p>The walk does not know which code paths run: a class reached only from a branch the mod guards (an optional
 * integration) counts as used. Quilt Loader refuses such a set of mods as a whole, so this is no stricter than Quilt.
 *
 * <p>A jar that cannot be read counts as holding no classes, so it neither blocks nor stands in; the link check reports
 * unreadable jars ({@code PLEXUS-COMPAT-118}). Not thread-safe: one instance per launch, used from one thread.
 */
public final class NestedLibraryUse {

    /** Class names (internal form) in each jar read so far, outside {@code META-INF/}. */
    private final Map<Path, Set<String>> classes = new HashMap<>();
    /** Classes each class of a mod jar refers to, by jar and class. */
    private final Map<Path, Map<String, Set<String>>> references = new HashMap<>();

    /**
     * The classes of {@code missingJars} that the entrypoints of {@code mod} reach on {@code side}: those Plexus Mod
     * Loader runs ({@link dev.plexusmodloader.compat.bridge.BridgeAssessment#entrypoints()}) and those another mod
     * runs ({@link dev.plexusmodloader.compat.bridge.ModLoaderBridge#entrypointsRunByOtherMods}, such as Quilt's {@code
     * init}, which QSL runs), read from the mod's metadata file.
     *
     * @see #usedClasses(Path, Collection, Collection, Collection)
     */
    public Map<Path, Set<String>> usedClasses(
            ForeignMod mod, GameSide side, Collection<Path> missingJars, Collection<Path> loadedJars) {
        List<String> entrypoints = new ArrayList<>();
        mod.assessment().entrypoints().forEach(entrypoint -> entrypoints.add(entrypoint.className()));
        metadataOf(mod)
                .ifPresent(metadata -> entrypoints.addAll(mod.bridge().entrypointsRunByOtherMods(metadata, side)));
        return usedClasses(mod.jar(), entrypoints, missingJars, loadedJars);
    }

    /** The metadata file of {@code mod}, or empty when its jar has none or cannot be read. */
    private static Optional<String> metadataOf(ForeignMod mod) {
        try (JarFile jar = new JarFile(mod.jar().toFile())) {
            JarEntry entry = jar.getJarEntry(mod.bridge().metadataPath());
            if (entry == null) {
                return Optional.empty();
            }
            try (InputStream in = jar.getInputStream(entry)) {
                return Optional.of(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            // The jar was read when the mod was assessed; if it cannot be read now, only its own entrypoints count.
            return Optional.empty();
        }
    }

    /**
     * The classes of {@code missingJars} that {@code modJar}'s entrypoints reach, by the missing jar that holds each.
     *
     * @param modJar the mod whose entrypoints are checked
     * @param entrypoints the entrypoint values from the mod's metadata; {@code a.Main::init} names class {@code a.Main},
     *     and a value that is not a class in {@code modJar} is skipped
     * @param missingJars jars of the mod's nested mods that are not loaded
     * @param loadedJars every other jar that is loaded; a class one of them holds is not missing
     * @return each missing jar whose classes are used, to those classes (binary names, sorted); empty when none
     */
    public Map<Path, Set<String>> usedClasses(
            Path modJar, Collection<String> entrypoints, Collection<Path> missingJars, Collection<Path> loadedJars) {
        Set<String> own = classesIn(modJar);
        Map<String, Path> missing = new HashMap<>();
        for (Path jar : missingJars) {
            for (String name : classesIn(jar)) {
                missing.putIfAbsent(name, jar);
            }
        }
        missing.keySet().removeAll(own);
        for (Path jar : loadedJars) {
            if (!jar.equals(modJar) && !missingJars.contains(jar)) {
                missing.keySet().removeAll(classesIn(jar));
            }
        }
        Map<Path, Set<String>> used = new LinkedHashMap<>();
        if (missing.isEmpty()) {
            return used;
        }
        Set<String> seen = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        for (String entrypoint : entrypoints) {
            String className =
                    entrypoint.contains("::") ? entrypoint.substring(0, entrypoint.indexOf("::")) : entrypoint;
            String internal = className.replace('.', '/');
            if (own.contains(internal) && seen.add(internal)) {
                queue.add(internal);
            }
        }
        Map<String, Set<String>> refs = referencesIn(modJar);
        while (!queue.isEmpty()) {
            for (String target : refs.getOrDefault(queue.poll(), Set.of())) {
                Path holder = missing.get(target);
                if (holder != null) {
                    used.computeIfAbsent(holder, jar -> new TreeSet<>()).add(target.replace('/', '.'));
                } else if (own.contains(target) && seen.add(target)) {
                    queue.add(target);
                }
            }
        }
        return used;
    }

    private Set<String> classesIn(Path jar) {
        return classes.computeIfAbsent(jar, path -> {
            Set<String> names = new HashSet<>();
            try (JarFile file = new JarFile(path.toFile())) {
                file.stream()
                        .map(JarEntry::getName)
                        .filter(NestedLibraryUse::isClassEntry)
                        .forEach(name -> names.add(name.substring(0, name.length() - ".class".length())));
            } catch (IOException e) {
                return Set.of();
            }
            return names;
        });
    }

    private Map<String, Set<String>> referencesIn(Path jar) {
        return references.computeIfAbsent(jar, path -> {
            Map<String, Set<String>> byClass = new HashMap<>();
            try (JarFile file = new JarFile(path.toFile())) {
                for (JarEntry entry : file.stream().toList()) {
                    if (!isClassEntry(entry.getName())) {
                        continue;
                    }
                    byte[] bytes;
                    try (InputStream in = file.getInputStream(entry)) {
                        bytes = in.readAllBytes();
                    }
                    String name = entry.getName().substring(0, entry.getName().length() - ".class".length());
                    byClass.put(name, referencedClasses(bytes));
                }
            } catch (IOException e) {
                return Map.of();
            }
            return byClass;
        });
    }

    /** The classes a class file names in its constant pool; array types count as their element class. */
    private static Set<String> referencedClasses(byte[] bytes) {
        ClassModel model;
        try {
            model = ClassFile.of().parse(bytes);
        } catch (IllegalArgumentException e) {
            // A class file this runtime cannot read; the link check reports it (PLEXUS-COMPAT-118).
            return Set.of();
        }
        Set<String> names = new HashSet<>();
        for (PoolEntry entry : model.constantPool()) {
            if (entry instanceof ClassEntry classEntry) {
                String name = classEntry.asInternalName();
                int dimensions = 0;
                while (dimensions < name.length() && name.charAt(dimensions) == '[') {
                    dimensions++;
                }
                if (dimensions > 0) {
                    if (!name.startsWith("L", dimensions) || !name.endsWith(";")) {
                        continue;
                    }
                    name = name.substring(dimensions + 1, name.length() - 1);
                }
                names.add(name);
            }
        }
        return names;
    }

    private static boolean isClassEntry(String name) {
        return name.endsWith(".class") && !name.startsWith("META-INF/") && !name.endsWith("module-info.class");
    }
}
