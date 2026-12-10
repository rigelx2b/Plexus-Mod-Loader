package dev.plexusmodloader.runtime.compat;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.runtime.discovery.ForeignModResolver.ForeignMod;
import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.attribute.InnerClassInfo;
import java.lang.classfile.attribute.StackMapFrameInfo;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.MethodHandleEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.ExceptionCatch;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.NewMultiArrayInstruction;
import java.lang.classfile.instruction.NewObjectInstruction;
import java.lang.classfile.instruction.NewReferenceArrayInstruction;
import java.lang.classfile.instruction.TypeCheckInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDesc;
import java.lang.constant.DirectMethodHandleDesc;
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
import java.util.function.Predicate;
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
 * <p>On a dedicated server, code that cannot run there is left out: a method that takes a class only the other side has
 * (a client class of the game, {@link #NestedLibraryUse(Predicate)}), and a private method that only such methods call
 * (in a class with nestmates, only a lambda body, since a nestmate's calls are not read). Their class references do not count, nor the outer class of a nested class only they name
 * (a reference in {@code InnerClasses} loads nothing). Scattered Shards 1.3.0 reaches its nested LibGui only that way,
 * and starts on a server without it (corpusQuilt 1.20.1, 2026-12-10). Code a server can run still counts, guarded or
 * not.
 *
 * <p>A jar that cannot be read counts as holding no classes, so it neither blocks nor stands in; the link check reports
 * unreadable jars ({@code PLEXUS-COMPAT-118}). Not thread-safe: one instance per launch, used from one thread.
 */
public final class NestedLibraryUse {

    /** Whether a class (internal name) is one only the other side has; never true on the client. */
    private final Predicate<String> otherSideClass;

    /** Class names (internal form) in each jar read so far, outside {@code META-INF/}. */
    private final Map<Path, Set<String>> classes = new HashMap<>();
    /** Classes each class of a mod jar refers to, by jar and class. */
    private final Map<Path, Map<String, Set<String>>> references = new HashMap<>();

    /** Counts every class reference of the code an entrypoint reaches, as on the client. */
    public NestedLibraryUse() {
        this(name -> false);
    }

    /**
     * @param otherSideClass whether a class (internal name) exists only for the other side, such as the game's client
     *     classes on a dedicated server ({@link ModLinkVerifier#otherSideClass}); code that takes one is left out
     */
    public NestedLibraryUse(Predicate<String> otherSideClass) {
        this.otherSideClass = otherSideClass;
    }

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
                    byClass.put(name, referencedClasses(bytes, path));
                }
            } catch (IOException e) {
                return Map.of();
            }
            return byClass;
        });
    }

    /**
     * The classes a class file names in its constant pool, but for those only code for the other side names; array
     * types count as their element class.
     */
    private Set<String> referencedClasses(byte[] bytes, Path jar) {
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
                elementClass(classEntry.asInternalName()).ifPresent(names::add);
            }
        }
        names.removeAll(otherSideOnly(model, classesIn(jar)));
        return names;
    }

    /**
     * The classes only {@code model}'s code for the other side names: the code of methods that take a class only the
     * other side has, and of private methods only such methods call, minus every class the rest of the class names
     * (its other methods' code and stack map frames, superclass, interfaces and nest), plus the outer class of a nested
     * class among them when only {@code InnerClasses} names it otherwise.
     */
    private Set<String> otherSideOnly(ClassModel model, Set<String> own) {
        Predicate<String> otherSide = name -> !own.contains(name) && otherSideClass.test(name);
        Map<String, MethodModel> methods = new LinkedHashMap<>();
        Set<String> skipped = new HashSet<>();
        for (MethodModel method : model.methods()) {
            String key = method.methodName().stringValue() + method.methodType().stringValue();
            methods.put(key, method);
            for (ClassDesc parameter : method.methodTypeSymbol().parameterList()) {
                if (!parameter.isPrimitive()
                        && elementClass(parameter.descriptorString())
                                .filter(otherSide)
                                .isPresent()) {
                    skipped.add(key);
                    break;
                }
            }
        }
        if (skipped.isEmpty()) {
            return Set.of();
        }
        String self = model.thisClass().asInternalName();
        // A nestmate (an inner class) may call a private method of this class too, and its calls are not seen here;
        // in a class with a nest only lambda bodies (synthetic) follow their callers.
        boolean nest = model.findAttribute(Attributes.nestHost()).isPresent()
                || model.findAttribute(Attributes.nestMembers()).isPresent();
        Map<String, Set<String>> callers = new HashMap<>();
        methods.forEach((key, method) -> callsOfOwnMethods(method, self)
                .forEach(callee ->
                        callers.computeIfAbsent(callee, k -> new HashSet<>()).add(key)));
        boolean changed = true;
        while (changed) {
            changed = false;
            for (Map.Entry<String, MethodModel> method : methods.entrySet()) {
                Set<String> calledFrom = callers.getOrDefault(method.getKey(), Set.of());
                int flags = method.getValue().flags().flagsMask();
                if ((flags & ClassFile.ACC_PRIVATE) != 0
                        && (!nest || (flags & ClassFile.ACC_SYNTHETIC) != 0)
                        && !calledFrom.isEmpty()
                        && skipped.containsAll(calledFrom)
                        && skipped.add(method.getKey())) {
                    changed = true;
                }
            }
        }
        Set<String> dropped = new HashSet<>();
        Set<String> kept = new HashSet<>();
        methods.forEach((key, method) -> classesInCode(method, skipped.contains(key) ? dropped : kept));
        model.superclass().ifPresent(superclass -> kept.add(superclass.asInternalName()));
        model.interfaces().forEach(type -> kept.add(type.asInternalName()));
        model.findAttribute(Attributes.nestHost())
                .ifPresent(host -> kept.add(host.nestHost().asInternalName()));
        model.findAttribute(Attributes.nestMembers())
                .ifPresent(members -> members.nestMembers().forEach(member -> kept.add(member.asInternalName())));
        dropped.removeAll(kept);
        model.findAttribute(Attributes.innerClasses()).ifPresent(inner -> {
            for (InnerClassInfo info : inner.classes()) {
                if (dropped.contains(info.innerClass().asInternalName())) {
                    info.outerClass().ifPresent(outer -> dropped.add(outer.asInternalName()));
                }
            }
        });
        dropped.removeAll(kept);
        return dropped;
    }

    /** The methods of {@code self} that {@code method} calls or makes a lambda of, as name plus descriptor. */
    private static Set<String> callsOfOwnMethods(MethodModel method, String self) {
        Set<String> callees = new HashSet<>();
        method.code().ifPresent(code -> {
            for (CodeElement element : code) {
                if (element instanceof InvokeInstruction invoke
                        && invoke.owner().asInternalName().equals(self)) {
                    callees.add(invoke.name().stringValue() + invoke.type().stringValue());
                } else if (element instanceof InvokeDynamicInstruction dynamic) {
                    for (ConstantDesc argument : dynamic.bootstrapArgs()) {
                        if (argument instanceof DirectMethodHandleDesc handle
                                && handle.owner().descriptorString().equals("L" + self + ";")) {
                            callees.add(handle.methodName() + handle.lookupDescriptor());
                        }
                    }
                }
            }
        });
        return callees;
    }

    /** Adds the classes the code of {@code method} names, in instructions, catch types and stack map frames. */
    private static void classesInCode(MethodModel method, Set<String> classes) {
        Optional<CodeModel> body = method.code();
        if (body.isEmpty()) {
            return;
        }
        for (CodeElement element : body.get()) {
            switch (element) {
                case InvokeInstruction invoke -> add(classes, invoke.owner());
                case FieldInstruction field -> add(classes, field.owner());
                case NewObjectInstruction object -> add(classes, object.className());
                case TypeCheckInstruction check -> add(classes, check.type());
                case NewReferenceArrayInstruction array -> add(classes, array.componentType());
                case NewMultiArrayInstruction array -> add(classes, array.arrayType());
                case ConstantInstruction.LoadConstantInstruction load -> {
                    if (load.constantEntry() instanceof ClassEntry type) {
                        add(classes, type);
                    } else if (load.constantEntry() instanceof MethodHandleEntry handle) {
                        add(classes, handle.reference().owner());
                    }
                }
                case ExceptionCatch handler -> handler.catchType().ifPresent(type -> add(classes, type));
                case InvokeDynamicInstruction dynamic -> {
                    for (ConstantDesc argument : dynamic.bootstrapArgs()) {
                        if (argument instanceof DirectMethodHandleDesc handle) {
                            elementClass(handle.owner().descriptorString()).ifPresent(classes::add);
                        }
                    }
                    elementClass(dynamic.bootstrapMethod().owner().descriptorString())
                            .ifPresent(classes::add);
                }
                default -> {}
            }
        }
        body.get()
                .findAttribute(Attributes.stackMapTable())
                .ifPresent(table -> table.entries().forEach(frame -> {
                    frame.locals().forEach(type -> addFrameType(classes, type));
                    frame.stack().forEach(type -> addFrameType(classes, type));
                }));
    }

    private static void add(Set<String> classes, ClassEntry type) {
        elementClass(type.asInternalName()).ifPresent(classes::add);
    }

    private static void addFrameType(Set<String> classes, StackMapFrameInfo.VerificationTypeInfo type) {
        if (type instanceof StackMapFrameInfo.ObjectVerificationTypeInfo object) {
            add(classes, object.className());
        }
    }

    /**
     * The class (internal name) a class entry, an array type or a field descriptor names: {@code a/B}, {@code
     * [La/B;} and {@code La/B;} name {@code a/B}; a primitive or an array of one names none.
     */
    private static Optional<String> elementClass(String name) {
        int dimensions = 0;
        while (dimensions < name.length() && name.charAt(dimensions) == '[') {
            dimensions++;
        }
        boolean descriptor = dimensions > 0 || (name.startsWith("L") && name.endsWith(";"));
        if (!descriptor) {
            return Optional.of(name);
        }
        if (!name.startsWith("L", dimensions) || !name.endsWith(";")) {
            return Optional.empty();
        }
        return Optional.of(name.substring(dimensions + 1, name.length() - 1));
    }

    private static boolean isClassEntry(String name) {
        return name.endsWith(".class") && !name.startsWith("META-INF/") && !name.endsWith("module-info.class");
    }
}
