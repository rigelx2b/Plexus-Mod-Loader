package dev.plexusmodloader.compat.forge;

import dev.plexusmodloader.api.runtime.GameSide;
import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.MemberRefEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.invoke.MethodType;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Forge on NeoForge (ADR-0051 81): which adapters of {@code forge-adapters.jar} ({@code
 * plexus-forge-on-neoforge-v26_2}) link against the NeoForge and Forge release of this launch. An adapter is ordinary
 * Java compiled against NeoForge 26.2's patched game, NeoForge's API and Forge's API; on another Minecraft version it
 * runs only when every class and member it names exists there. The check reads the constant pools of the adapter's
 * classes, and of the jar's other classes they name, before the game starts, so an adapter that does not fit leaves out
 * the Forge mods that need it ({@code PLEXUS-COMPAT-229}) instead of failing in the game.
 *
 * <p>The jar's index ({@link #INDEX}) lists each adapter with the side it runs on and the Forge classes it makes work.
 *
 * <p>Thread: stateless.
 */
final class ForgeAdapterCheck {

    /** The index in the adapters' jar: {@code <adapter class> = <both|client> <Forge classes, separated by spaces>}. */
    static final String INDEX = "META-INF/plexusmodloader/forge-adapters.properties";

    static final String PACKAGE = "dev/plexusmodloader/compat/forge/adapter/";

    private static final List<String> CHECKED = List.of("net/minecraft/", "net/neoforged/", "net/minecraftforge/");

    /**
     * An adapter of the index.
     *
     * @param name its simple class name
     * @param clientOnly whether it names client classes and runs in a client game only
     * @param forgeClasses the internal names of the Forge classes mods may name because of it
     */
    record Adapter(String name, boolean clientOnly, Set<String> forgeClasses) {
        Adapter {
            forgeClasses = Set.copyOf(forgeClasses);
        }

        boolean runsOn(GameSide side) {
            return !clientOnly || side == GameSide.CLIENT;
        }
    }

    /**
     * What the check found.
     *
     * @param fitting the names of the adapters to install
     * @param unfit by Forge class, what its adapter lacks in this release; absent when one adapter for the class fits
     */
    record Result(List<String> fitting, Map<String, String> unfit) {
        Result {
            fitting = List.copyOf(fitting);
            unfit = Map.copyOf(unfit);
        }

        /** This result without {@code adapter}, for the reason {@code lacks}, when it is among the fitting ones. */
        Result without(Adapter adapter, String lacks) {
            if (!fitting.contains(adapter.name())) {
                return this;
            }
            List<String> others = new ArrayList<>(fitting);
            others.remove(adapter.name());
            Map<String, String> reasons = new TreeMap<>(unfit);
            adapter.forgeClasses().forEach(forge -> reasons.put(forge, adapter.name() + " lacks " + lacks));
            return new Result(others, reasons);
        }
    }

    private ForgeAdapterCheck() {}

    /** The adapters {@code adapters} lists, in the order of their names. */
    static List<Adapter> index(Path adapters) throws IOException {
        Properties properties = new Properties();
        try (JarFile jar = new JarFile(adapters.toFile())) {
            JarEntry entry = jar.getJarEntry(INDEX);
            if (entry == null) {
                throw new IOException(adapters.getFileName() + " has no " + INDEX);
            }
            try (InputStream input = jar.getInputStream(entry)) {
                properties.load(input);
            }
        }
        List<Adapter> found = new ArrayList<>();
        for (String name : new TreeSet<>(properties.stringPropertyNames())) {
            String[] words = properties.getProperty(name).strip().split("\\s+");
            if (!words[0].equals("both") && !words[0].equals("client")) {
                throw new IOException(INDEX + ": " + name + " has no side (both or client)");
            }
            found.add(new Adapter(
                    name,
                    words[0].equals("client"),
                    new TreeSet<>(List.of(words).subList(1, words.length))));
        }
        return found;
    }

    /**
     * Checks the adapters that run on {@code side} against {@code jars}, the game NeoForge patched, NeoForge's API and
     * libraries, and Forge's API. A Forge class with two adapters (one for each shape of a NeoForge event, for example)
     * works when one of them fits.
     *
     * @throws IOException when a jar cannot be read
     */
    static Result check(Path adapters, List<Path> jars, GameSide side) throws IOException {
        List<String> fitting = new ArrayList<>();
        Map<String, List<String>> unfit = new TreeMap<>();
        Set<String> working = new HashSet<>();
        try (Classes classes = new Classes(adapters, jars)) {
            for (Adapter adapter : index(adapters)) {
                if (!adapter.runsOn(side)) {
                    continue;
                }
                List<String> missing = missing(classes, PACKAGE + adapter.name());
                if (missing.isEmpty()) {
                    fitting.add(adapter.name());
                    working.addAll(adapter.forgeClasses());
                } else {
                    for (String forge : adapter.forgeClasses()) {
                        unfit.computeIfAbsent(forge, key -> new ArrayList<>())
                                .add(adapter.name() + " lacks " + String.join(", ", missing));
                    }
                }
            }
        }
        unfit.keySet().removeAll(working);
        Map<String, String> reasons = new LinkedHashMap<>();
        unfit.forEach((forge, lacks) -> reasons.put(forge, String.join("; ", lacks)));
        return new Result(fitting, reasons);
    }

    /** The classes and members that {@code adapter}, its nested classes and the helpers they name lack. */
    private static List<String> missing(Classes classes, String adapter) throws IOException {
        Set<String> missing = new TreeSet<>();
        Set<String> seen = new HashSet<>();
        Deque<String> open = new ArrayDeque<>(classes.adapterClasses(adapter));
        if (open.isEmpty()) {
            return List.of(adapter);
        }
        while (!open.isEmpty()) {
            String name = open.removeFirst();
            if (!seen.add(name)) {
                continue;
            }
            ClassModel model = classes.find(name);
            if (model == null) {
                missing.add(name);
                continue;
            }
            for (PoolEntry entry : model.constantPool()) {
                if (entry instanceof ClassEntry named) {
                    String type = element(named.asInternalName());
                    if (type.startsWith(PACKAGE)) {
                        open.add(type);
                    } else if (checked(type) && classes.find(type) == null) {
                        missing.add(type);
                    }
                } else if (entry instanceof MemberRefEntry member) {
                    String owner = member.owner().asInternalName();
                    if (checked(owner)
                            && classes.find(owner) != null
                            && !has(
                                    classes,
                                    owner,
                                    member.name().stringValue(),
                                    member.type().stringValue(),
                                    new HashSet<>())) {
                        missing.add(owner + "." + member.name().stringValue()
                                + member.type().stringValue());
                    }
                }
            }
        }
        return List.copyOf(missing);
    }

    private static boolean checked(String name) {
        return CHECKED.stream().anyMatch(name::startsWith);
    }

    /** The class of an array type's elements, or the name itself. */
    private static String element(String name) {
        if (!name.startsWith("[")) {
            return name;
        }
        String type = name.substring(name.lastIndexOf('[') + 1);
        return type.startsWith("L") ? type.substring(1, type.length() - 1) : "";
    }

    /**
     * Whether {@code owner} or a class or interface above it declares the member; also when the search leaves the
     * checked classes (a library or JDK superclass), which these releases share.
     */
    private static boolean has(Classes classes, String owner, String name, String type, Set<String> seen)
            throws IOException {
        if (!seen.add(owner)) {
            return false;
        }
        ClassModel model = classes.find(owner);
        if (model == null) {
            return owner.startsWith("java/") ? inJdk(owner, name, type) : !checked(owner);
        }
        boolean declared = type.startsWith("(")
                ? model.methods().stream()
                        .anyMatch(method -> method.methodName().equalsString(name)
                                && method.methodType().equalsString(type))
                : model.fields().stream()
                        .anyMatch(field -> field.fieldName().equalsString(name)
                                && field.fieldType().equalsString(type));
        if (declared) {
            return true;
        }
        if (model.superclass().isPresent()
                && has(classes, model.superclass().get().asInternalName(), name, type, seen)) {
            return true;
        }
        for (ClassEntry face : model.interfaces()) {
            if (has(classes, face.asInternalName(), name, type, seen)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the JDK class {@code owner} (a record's or enum's superclass, for example) has the member or inherits it. */
    private static boolean inJdk(String owner, String name, String type) {
        try {
            for (Class<?> jdk = Class.forName(owner.replace('/', '.'), false, null);
                    jdk != null;
                    jdk = jdk.getSuperclass()) {
                for (Method method : jdk.getDeclaredMethods()) {
                    if (method.getName().equals(name)
                            && MethodType.methodType(method.getReturnType(), method.getParameterTypes())
                                    .descriptorString()
                                    .equals(type)) {
                        return true;
                    }
                }
                for (Constructor<?> constructor : jdk.getDeclaredConstructors()) {
                    if (name.equals("<init>")
                            && MethodType.methodType(void.class, constructor.getParameterTypes())
                                    .descriptorString()
                                    .equals(type)) {
                        return true;
                    }
                }
            }
            return false;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    /** The classes of the jars, parsed when first asked for; the first jar with a class wins. */
    private static final class Classes implements AutoCloseable {
        private final List<JarFile> jars = new ArrayList<>();
        private final Map<String, ClassModel> models = new HashMap<>();

        Classes(Path adapters, List<Path> others) throws IOException {
            try {
                jars.add(new JarFile(adapters.toFile()));
                for (Path jar : others) {
                    jars.add(new JarFile(jar.toFile()));
                }
            } catch (IOException e) {
                close();
                throw e;
            }
        }

        /** {@code adapter} and its nested classes in the adapters' jar. */
        List<String> adapterClasses(String adapter) {
            return jars.getFirst().stream()
                    .map(JarEntry::getName)
                    .filter(name -> name.equals(adapter + ".class")
                            || name.startsWith(adapter + "$") && name.endsWith(".class"))
                    .map(name -> name.substring(0, name.length() - ".class".length()))
                    .toList();
        }

        ClassModel find(String name) throws IOException {
            if (models.containsKey(name)) {
                return models.get(name);
            }
            ClassModel model = null;
            for (JarFile jar : jars) {
                JarEntry entry = jar.getJarEntry(name + ".class");
                if (entry != null) {
                    try (InputStream input = jar.getInputStream(entry)) {
                        model = ClassFile.of().parse(input.readAllBytes());
                    } catch (IllegalArgumentException e) {
                        throw new IOException(name + " in " + jar.getName() + ": " + e, e);
                    }
                    break;
                }
            }
            models.put(name, model);
            return model;
        }

        @Override
        public void close() throws IOException {
            for (JarFile jar : jars) {
                jar.close();
            }
        }
    }
}
