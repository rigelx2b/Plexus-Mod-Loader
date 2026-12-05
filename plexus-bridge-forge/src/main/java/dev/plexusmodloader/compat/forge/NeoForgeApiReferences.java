package dev.plexusmodloader.compat.forge;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.MethodTypeEntry;
import java.lang.classfile.constantpool.NameAndTypeEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarInputStream;

/**
 * NeoForge mods that name NeoForge classes the running NeoForge release does not have ({@code PLEXUS-COMPAT-231}, a
 * warning; ADR-0026 29). A mod that declares only a Minecraft range is loaded by FML with any NeoForge release of that
 * version, and stops with {@code NoClassDefFoundError} once it reaches a class a newer release added (Lambda Dynamic
 * Lights 4.11.2+26.1.2 uses {@code TagsUpdatedEvent$ClientPacketReceived}, which NeoForge 26.1.0.19-beta lacks). The
 * mod still runs: the reference may sit on a path it never takes, or behind a version check, and FML loads it, so
 * leaving it out would differ from NeoForge.
 *
 * <p>The classes named are those of each class's constant pool (class entries and the descriptors of member references,
 * method types and its own fields and methods) in the {@code net/neoforged/} packages. A class is there when one of
 * NeoForge's jars or any installed NeoForge mod (with the jars nested in it, {@code META-INF/jarjar/}) has it. Class
 * files this Java cannot read are skipped; another check reports them.
 *
 * <p>Thread: any; no state.
 */
final class NeoForgeApiReferences {

    static final String CODE = "PLEXUS-COMPAT-231";

    private static final String PACKAGE = "net/neoforged/";
    private static final String NESTED = "META-INF/jarjar/";
    private static final String VERSIONED = "META-INF/versions/";
    private static final int NESTING = 8;
    private static final int EXAMPLES = 5;

    private NeoForgeApiReferences() {}

    /**
     * For each of {@code modJars} that names NeoForge classes none of {@code neoForgeJars} and {@code modJars} has, those
     * classes in internal form, sorted; jars that name none are absent.
     *
     * @throws IOException when a jar cannot be read
     */
    static Map<Path, SortedSet<String>> missing(List<Path> modJars, List<Path> neoForgeJars) throws IOException {
        Set<String> present = new HashSet<>();
        for (Path jar : neoForgeJars) {
            try (JarFile file = new JarFile(jar.toFile())) {
                classesIn(file, present);
            }
        }
        for (Path jar : modJars) {
            try (JarFile file = new JarFile(jar.toFile())) {
                classesIn(file, present);
            }
        }
        Map<Path, SortedSet<String>> missing = new LinkedHashMap<>();
        for (Path jar : modJars) {
            SortedSet<String> absent = new TreeSet<>();
            try (JarFile file = new JarFile(jar.toFile())) {
                Enumeration<JarEntry> entries = file.entries();
                while (entries.hasMoreElements()) {
                    JarEntry entry = entries.nextElement();
                    if (!entry.getName().endsWith(".class") || entry.getName().startsWith(NESTED)) {
                        continue;
                    }
                    try (InputStream input = file.getInputStream(entry)) {
                        for (String named : neoForgeClassesNamed(input.readAllBytes())) {
                            if (!present.contains(named)) {
                                absent.add(named);
                            }
                        }
                    }
                }
            }
            if (!absent.isEmpty()) {
                missing.put(jar, absent);
            }
        }
        return missing;
    }

    /**
     * One warning per mod file name: a jar built for several loaders comes in twice when it is installed for each of
     * them (the corpus's fabric/ and neoforge/ copies of Lambda Dynamic Lights), and the warning names only the file.
     */
    static List<String> warnings(Map<Path, SortedSet<String>> missing, String neoForgeVersion) {
        return missing.entrySet().stream()
                .map(entry -> warning(entry.getKey(), neoForgeVersion, entry.getValue()))
                .distinct()
                .toList();
    }

    /** The log line for {@code jar}, which names {@code classes} that NeoForge {@code neoForgeVersion} lacks. */
    static String warning(Path jar, String neoForgeVersion, SortedSet<String> classes) {
        List<String> examples = classes.stream()
                .limit(EXAMPLES)
                .map(name -> name.replace('/', '.'))
                .toList();
        String more = classes.size() > EXAMPLES ? " and " + (classes.size() - EXAMPLES) + " more" : "";
        return CODE + " NeoForge mod file " + jar.getFileName() + " names " + classes.size()
                + " NeoForge class(es) that NeoForge " + neoForgeVersion + " does not have: "
                + String.join(", ", examples) + more + ". It is loaded, as NeoForge loads it, but may stop with"
                + " NoClassDefFoundError where it uses them; it was likely built for a newer NeoForge release of this"
                + " Minecraft version";
    }

    /** The {@code net/neoforged/} classes the class file {@code bytes} names; empty when this Java cannot read it. */
    static Set<String> neoForgeClassesNamed(byte[] bytes) {
        ClassModel model;
        try {
            model = ClassFile.of().parse(bytes);
        } catch (IllegalArgumentException unreadable) {
            // A class file newer than this Java reads; the link check reports it (PLEXUS-COMPAT-118) where it applies.
            return Set.of();
        }
        Set<String> named = new HashSet<>();
        String own = model.thisClass().asInternalName();
        for (PoolEntry entry : model.constantPool()) {
            switch (entry) {
                case ClassEntry type -> addElementType(type.asInternalName(), named);
                case NameAndTypeEntry member -> addDescriptor(member.type().stringValue(), named);
                case MethodTypeEntry method -> addDescriptor(method.descriptor().stringValue(), named);
                default -> {}
            }
        }
        for (FieldModel field : model.fields()) {
            addDescriptor(field.fieldType().stringValue(), named);
        }
        for (MethodModel method : model.methods()) {
            addDescriptor(method.methodType().stringValue(), named);
        }
        named.remove(own);
        named.removeIf(name -> !name.startsWith(PACKAGE));
        return named;
    }

    private static void classesIn(JarFile jar, Set<String> classes) throws IOException {
        Enumeration<JarEntry> entries = jar.entries();
        while (entries.hasMoreElements()) {
            JarEntry entry = entries.nextElement();
            if (entry.getName().startsWith(NESTED) && entry.getName().endsWith(".jar")) {
                try (InputStream input = jar.getInputStream(entry)) {
                    nestedClasses(input.readAllBytes(), classes, 1);
                }
            } else {
                addClassFile(entry.getName(), classes);
            }
        }
    }

    private static void nestedClasses(byte[] jar, Set<String> classes, int depth) throws IOException {
        List<byte[]> deeper = new ArrayList<>();
        try (JarInputStream input = new JarInputStream(new ByteArrayInputStream(jar))) {
            for (JarEntry entry = input.getNextJarEntry(); entry != null; entry = input.getNextJarEntry()) {
                if (entry.getName().startsWith(NESTED) && entry.getName().endsWith(".jar")) {
                    if (depth < NESTING) {
                        deeper.add(input.readAllBytes());
                    }
                } else {
                    addClassFile(entry.getName(), classes);
                }
            }
        }
        for (byte[] nested : deeper) {
            nestedClasses(nested, classes, depth + 1);
        }
    }

    private static void addClassFile(String entryName, Set<String> classes) {
        if (!entryName.endsWith(".class")) {
            return;
        }
        String name = entryName;
        if (name.startsWith(VERSIONED)) {
            int slash = name.indexOf('/', VERSIONED.length());
            if (slash < 0) {
                return;
            }
            name = name.substring(slash + 1);
        }
        classes.add(name.substring(0, name.length() - ".class".length()));
    }

    private static void addElementType(String internalName, Set<String> named) {
        if (!internalName.startsWith("[")) {
            named.add(internalName);
            return;
        }
        addDescriptor(internalName, named);
    }

    private static void addDescriptor(String descriptor, Set<String> named) {
        int index = 0;
        while ((index = descriptor.indexOf('L', index)) >= 0) {
            int end = descriptor.indexOf(';', index);
            if (end < 0) {
                return;
            }
            named.add(descriptor.substring(index + 1, end));
            index = end + 1;
        }
    }
}
