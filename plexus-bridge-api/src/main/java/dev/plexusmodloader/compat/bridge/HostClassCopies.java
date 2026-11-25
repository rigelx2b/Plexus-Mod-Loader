package dev.plexusmodloader.compat.bridge;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.classfile.AccessFlags;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;
import java.lang.reflect.AccessFlag;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Forge on NeoForge (ADR-0051 decision 35): a mod jar's classes in packages that the host loader's own jars already
 * define. Java modules cannot both export one package to a mod, so FML stops the game with a {@code ResolutionException}
 * when it builds its layer with such a jar (Forge Config API Port carries a copy of NeoForge's config API, {@code
 * net/neoforged/neoforge/common} and {@code net/neoforged/fml/config}, for MinecraftForge). When every class of such a
 * package is a copy of the host's class of the same name, with each of its fields and non-private methods there too,
 * the mod's code links to the host's classes the same way; the host hands the jar over without those packages ({@link
 * #copiedPackages}). Otherwise the copy is a mismatch ({@link #mismatches}) and the mod is left out.
 *
 * <p>Thread: immutable once built; {@link #of} reads jars on the calling thread.
 */
@ApiStability(StabilityLevel.INTERNAL)
public final class HostClassCopies {

    private final Set<String> packages;
    private final TreeMap<String, List<String>> mismatches;

    private HostClassCopies(Set<String> packages, TreeMap<String, List<String>> mismatches) {
        this.packages = Set.copyOf(packages);
        this.mismatches = mismatches;
    }

    /**
     * The packages (internal names, such as {@code net/neoforged/neoforge/common}) that the classes of {@code jars}
     * belong to.
     *
     * @throws UncheckedIOException when a jar cannot be read
     */
    public static Set<String> packages(Collection<Path> jars) {
        Set<String> packages = new HashSet<>();
        for (Path jar : jars) {
            try (JarFile file = new JarFile(jar.toFile())) {
                Enumeration<JarEntry> entries = file.entries();
                while (entries.hasMoreElements()) {
                    String name = entries.nextElement().getName();
                    String found = packageOf(name);
                    if (found != null) {
                        packages.add(found);
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException("Failed to read " + jar, e);
            }
        }
        return packages;
    }

    /**
     * The copies {@code modJar} carries of classes in {@code hostPackages}, each checked against the host's class that
     * {@code hostClass} reads (by internal name).
     *
     * @throws UncheckedIOException when the mod jar cannot be read
     */
    public static HostClassCopies of(
            Path modJar, Set<String> hostPackages, Function<String, Optional<byte[]>> hostClass) {
        Set<String> found = new TreeSet<>();
        TreeMap<String, List<String>> mismatches = new TreeMap<>();
        try (JarFile file = new JarFile(modJar.toFile())) {
            Enumeration<JarEntry> entries = file.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String pkg = packageOf(entry.getName());
                if (pkg == null || !hostPackages.contains(pkg)) {
                    continue;
                }
                found.add(pkg);
                String internal = entry.getName().substring(0, entry.getName().length() - ".class".length());
                byte[] copy;
                try (InputStream input = file.getInputStream(entry)) {
                    copy = input.readAllBytes();
                }
                List<String> lacking = hostClass
                        .apply(internal)
                        .map(host -> lacking(copy, host))
                        .orElse(List.of("the host has no such class"));
                if (!lacking.isEmpty()) {
                    mismatches.put(internal, lacking);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read " + modJar, e);
        }
        return new HostClassCopies(found, mismatches);
    }

    /** The packages of the host's that the mod jar has classes in; empty when it has none. */
    public Set<String> hiddenPackages() {
        return packages;
    }

    /**
     * One line for each copied class that does not match the host's, with what the host's lacks; empty when every copy
     * matches.
     */
    public List<String> mismatches() {
        List<String> lines = new ArrayList<>();
        mismatches.forEach((name, lacking) -> lines.add(name + " (" + String.join(", ", lacking) + ")"));
        return lines;
    }

    /** Whether an entry name (with {@code /} separators) lies in one of {@code packages}, directly. */
    public static boolean inPackages(String entryName, Set<String> packages) {
        int slash = entryName.lastIndexOf('/');
        return slash > 0 && packages.contains(entryName.substring(0, slash));
    }

    private static String packageOf(String entryName) {
        if (!entryName.endsWith(".class") || entryName.startsWith("META-INF/")) {
            return null;
        }
        int slash = entryName.lastIndexOf('/');
        return slash > 0 ? entryName.substring(0, slash) : null;
    }

    /**
     * The packages of {@code hostPackages} that {@code modJar} has classes in, which the host hides from FML once the
     * pre-launch check ({@link #of}) found every copy matching.
     *
     * @throws UncheckedIOException when the mod jar cannot be read
     */
    public static Set<String> copiedPackages(Path modJar, Set<String> hostPackages) {
        Set<String> found = new TreeSet<>();
        try (JarFile file = new JarFile(modJar.toFile())) {
            Enumeration<JarEntry> entries = file.entries();
            while (entries.hasMoreElements()) {
                String pkg = packageOf(entries.nextElement().getName());
                if (pkg != null && hostPackages.contains(pkg)) {
                    found.add(pkg);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read " + modJar, e);
        }
        return found;
    }

    /** The copy's non-private fields and methods that {@code host} does not declare with the same descriptor. */
    private static List<String> lacking(byte[] copy, byte[] host) {
        ClassModel copied = ClassFile.of().parse(copy);
        ClassModel own = ClassFile.of().parse(host);
        Set<String> members = new HashSet<>();
        for (FieldModel field : own.fields()) {
            members.add(
                    field.fieldName().stringValue() + ":" + field.fieldType().stringValue());
        }
        for (MethodModel method : own.methods()) {
            members.add(method.methodName().stringValue() + method.methodType().stringValue());
        }
        List<String> lacking = new ArrayList<>();
        for (FieldModel field : copied.fields()) {
            if (isPrivate(field.flags())) {
                continue;
            }
            String member =
                    field.fieldName().stringValue() + ":" + field.fieldType().stringValue();
            if (!members.contains(member)) {
                lacking.add(member);
            }
        }
        for (MethodModel method : copied.methods()) {
            if (isPrivate(method.flags())) {
                continue;
            }
            String member =
                    method.methodName().stringValue() + method.methodType().stringValue();
            if (!members.contains(member)) {
                lacking.add(member);
            }
        }
        return lacking;
    }

    private static boolean isPrivate(AccessFlags flags) {
        return flags.has(AccessFlag.PRIVATE);
    }
}
