package dev.plexusmodloader.runtime.compat;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.classfile.Annotation;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.attribute.CodeAttribute;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.NewObjectInstruction;
import java.lang.reflect.AccessFlag;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Forge on NeoForge, ADR-0051 decision 53: Forge mods whose construction reads the client's {@code Minecraft}. A
 * MinecraftForge client constructs its mods inside {@code Minecraft.<init>}, after {@code Minecraft.instance} is set;
 * NeoForge constructs them in {@code Main.main}, before the {@code Minecraft} exists, so such a mod stops the client at
 * startup ({@code NullPointerException}, as Simple Voice Chat and Mouse Tweaks do). Until the owner settles when the host
 * constructs Forge mods (an open design question in {@code docs/plans/FORGE_ON_NEOFORGE.md}), the pre-launch check
 * leaves them out on a client.
 *
 * <p>The check follows the code a construction runs, within the mod's own jar: from each {@code @Mod} class's static
 * initializer and constructors, every method a call names (with, for a call whose named method has no body, the bodies
 * of the jar's subclasses that declare it) and the static initializer of every jar class it creates, calls statically
 * or whose static field it uses. A body that calls {@code Minecraft.getInstance()} or reads {@code Minecraft.instance}
 * names the mod. Lambda bodies and method references are not followed: a listener runs later, when its event comes.
 * Branches are not read, so a call behind a test that is false at construction also names the mod.
 *
 * <p>Thread: any; nothing is shared.
 */
public final class ForgeOnNeoForgeConstruction {

    static final String MINECRAFT = "net/minecraft/client/Minecraft";
    private static final String MOD = "Lnet/minecraftforge/fml/common/Mod;";

    private ForgeOnNeoForgeConstruction() {}

    /** A method by owner, name and descriptor. */
    private record Method(String owner, String name, String descriptor) {
        @Override
        public String toString() {
            return owner.substring(owner.lastIndexOf('/') + 1) + "." + name;
        }
    }

    /**
     * The pre-launch check's reason to leave {@code jar} out on {@code side} when {@code host} hosts the game, or empty:
     * only a client has a {@code Minecraft} to read, so a server gives none.
     *
     * @throws UncheckedIOException when the jar cannot be read
     */
    static Optional<String> reason(Path jar, dev.plexusmodloader.api.runtime.GameSide side, String host) {
        if (side != dev.plexusmodloader.api.runtime.GameSide.CLIENT) {
            return Optional.empty();
        }
        return readsMinecraft(jar)
                .map(chain -> "construction reads the client's Minecraft, which " + host
                        + " makes only after constructing mods (" + chain + "; ADR-0051 53)");
    }

    /** The Forge events a mod constructed late would never get (ADR-0051 57): posted once, before {@code Minecraft}. */
    static final List<String> NEW_REGISTRY_EVENTS = List.of(
            "net/minecraftforge/registries/NewRegistryEvent", "net/minecraftforge/registries/DataPackRegistryEvent");

    /**
     * The pre-launch check's reason to leave {@code jar} out on {@code side} when {@code host} constructs it late (it
     * reads the client's {@code Minecraft}, ADR-0051 54) and it names one of {@link #NEW_REGISTRY_EVENTS}, or empty: those
     * events have been posted on Forge's static buses by then, and posting them again would reach the other Forge mods a
     * second time. A mod made late only because it requires such a mod is not checked.
     *
     * @throws UncheckedIOException when the jar cannot be read
     */
    static Optional<String> lateAfterNewRegistries(
            Path jar, dev.plexusmodloader.api.runtime.GameSide side, String host) {
        if (side != dev.plexusmodloader.api.runtime.GameSide.CLIENT) {
            return Optional.empty();
        }
        Optional<String> chain = readsMinecraft(jar);
        if (chain.isEmpty()) {
            return Optional.empty();
        }
        try (JarFile file = new JarFile(jar.toFile())) {
            Enumeration<JarEntry> entries = file.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                if (!entry.getName().endsWith(".class")) {
                    continue;
                }
                String text;
                try (InputStream input = file.getInputStream(entry)) {
                    text = new String(input.readAllBytes(), StandardCharsets.ISO_8859_1);
                }
                for (String event : NEW_REGISTRY_EVENTS) {
                    if (text.contains(event)) {
                        return Optional.of("constructed late (" + chain.get() + "; ADR-0051 54), after " + host
                                + " posted the new registry events this mod listens to (" + event + "; ADR-0051 57)");
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read " + jar, e);
        }
        return Optional.empty();
    }

    /**
     * Of {@code jars}, those whose construction reads the client's {@code Minecraft} on {@code side}, with the call chain
     * that does, in {@code jars} order; none on a server. A host that constructs Forge mods where MinecraftForge does
     * holds these back to construct them there (ADR-0051 54, {@code GameHost.constructForgeModsLate}), instead of the
     * runtime leaving them out (decision 53, {@link #reason}). The same walk names both, so its false positives (a call
     * behind a branch that is false at construction) take the late path too, as the owner approved.
     *
     * @throws UncheckedIOException when a jar cannot be read
     */
    public static Map<Path, String> late(List<Path> jars, dev.plexusmodloader.api.runtime.GameSide side) {
        Map<Path, String> late = new LinkedHashMap<>();
        if (side != dev.plexusmodloader.api.runtime.GameSide.CLIENT) {
            return late;
        }
        for (Path jar : jars) {
            readsMinecraft(jar).ifPresent(chain -> late.put(jar, chain));
        }
        return late;
    }

    /**
     * The call chain by which constructing a {@code @Mod} class of {@code jar} reaches the client's {@code Minecraft},
     * from the {@code @Mod} class to the method that reads it, or empty when no construction does.
     *
     * @throws UncheckedIOException when the jar cannot be read
     */
    static Optional<String> readsMinecraft(Path jar) {
        try (JarFile file = new JarFile(jar.toFile())) {
            return new Walk(file).find();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read " + jar, e);
        }
    }

    /** One search over one jar's classes, parsed as they are reached. */
    private static final class Walk {

        private final JarFile jar;
        private final Map<String, Optional<ClassModel>> classes = new HashMap<>();
        private Map<String, List<String>> subclasses;
        private String reading;

        Walk(JarFile jar) {
            this.jar = jar;
        }

        Optional<String> find() {
            Map<Method, Method> from = new LinkedHashMap<>();
            Deque<Method> work = new ArrayDeque<>();
            for (String mod : modClasses()) {
                ClassModel model = model(mod).orElseThrow();
                for (MethodModel method : model.methods()) {
                    String name = method.methodName().stringValue();
                    if (name.equals("<init>") || name.equals("<clinit>")) {
                        Method start = new Method(mod, name, method.methodType().stringValue());
                        if (from.putIfAbsent(start, start) == null) {
                            work.add(start);
                        }
                    }
                }
            }
            while (!work.isEmpty()) {
                Method current = work.poll();
                List<Method> next = body(current, from);
                if (reading != null) {
                    return Optional.of(reading);
                }
                for (Method method : next) {
                    if (from.putIfAbsent(method, current) == null) {
                        work.add(method);
                    }
                }
            }
            return Optional.empty();
        }

        /**
         * The methods {@code method}'s body leads to; when it reads {@code Minecraft}, sets {@link #reading} to the
         * chain instead. Returns no methods when the body is not in the jar.
         */
        private List<Method> body(Method method, Map<Method, Method> from) {
            Optional<MethodModel> model = declared(method);
            if (model.isEmpty()) {
                return List.of();
            }
            Optional<CodeAttribute> code = model.get().findAttribute(Attributes.code());
            if (code.isEmpty()) {
                return List.of();
            }
            List<Method> next = new ArrayList<>();
            for (var element : code.get()) {
                if (element instanceof InvokeInstruction invoke) {
                    String owner = invoke.owner().asInternalName();
                    String name = invoke.name().stringValue();
                    if (owner.equals(MINECRAFT) && name.equals("getInstance")) {
                        reading = chain(method, from) + " calls Minecraft.getInstance()";
                        return List.of();
                    }
                    if (!inJar(owner)) {
                        continue;
                    }
                    staticInit(owner, next);
                    Method target = new Method(owner, name, invoke.type().stringValue());
                    if (invoke.opcode() == Opcode.INVOKESTATIC || invoke.opcode() == Opcode.INVOKESPECIAL) {
                        next.add(resolve(target));
                    } else {
                        Method resolved = resolve(target);
                        next.add(resolved);
                        if (!hasBody(resolved)) {
                            // An instance of the overriding class exists by then, made where the walk does not see
                            // (a service loader, reflection): its constructors run before this call does.
                            for (Method override : overrides(target)) {
                                next.add(override);
                                next.addAll(constructors(override.owner()));
                            }
                        }
                    }
                } else if (element instanceof FieldInstruction field) {
                    String owner = field.owner().asInternalName();
                    if (owner.equals(MINECRAFT) && field.name().equalsString("instance")) {
                        reading = chain(method, from) + " reads Minecraft.instance";
                        return List.of();
                    }
                    if (field.opcode() == Opcode.GETSTATIC || field.opcode() == Opcode.PUTSTATIC) {
                        staticInit(owner, next);
                    }
                } else if (element instanceof NewObjectInstruction created) {
                    staticInit(created.className().asInternalName(), next);
                }
            }
            return next;
        }

        private List<Method> constructors(String owner) {
            return model(owner)
                    .map(model -> model.methods().stream()
                            .filter(method -> method.methodName().equalsString("<init>"))
                            .map(method -> new Method(
                                    owner, "<init>", method.methodType().stringValue()))
                            .toList())
                    .orElse(List.of());
        }

        private void staticInit(String owner, List<Method> next) {
            if (inJar(owner)) {
                next.add(new Method(owner, "<clinit>", "()V"));
            }
        }

        /** The method {@code target} names, as declared by its owner or the nearest superclass in the jar. */
        private Method resolve(Method target) {
            String owner = target.owner();
            while (owner != null && inJar(owner)) {
                Method candidate = new Method(owner, target.name(), target.descriptor());
                if (declared(candidate).isPresent()) {
                    return candidate;
                }
                owner = model(owner)
                        .flatMap(ClassModel::superclass)
                        .map(superclass -> superclass.asInternalName())
                        .orElse(null);
            }
            return target;
        }

        private boolean hasBody(Method method) {
            return declared(method)
                    .flatMap(model -> model.findAttribute(Attributes.code()))
                    .isPresent();
        }

        /** The bodies of {@code target} that the jar's subtypes of its owner declare. */
        private List<Method> overrides(Method target) {
            List<Method> found = new ArrayList<>();
            Deque<String> pending = new ArrayDeque<>(subclasses().getOrDefault(target.owner(), List.of()));
            Set<String> seen = new java.util.HashSet<>();
            while (!pending.isEmpty()) {
                String type = pending.poll();
                if (!seen.add(type)) {
                    continue;
                }
                Method candidate = new Method(type, target.name(), target.descriptor());
                if (hasBody(candidate)) {
                    found.add(candidate);
                }
                pending.addAll(subclasses().getOrDefault(type, List.of()));
            }
            return found;
        }

        /** Each class and interface of the jar to the jar's classes that extend or implement it, built once. */
        private Map<String, List<String>> subclasses() {
            if (subclasses == null) {
                subclasses = new HashMap<>();
                for (String name : classNames()) {
                    model(name).ifPresent(model -> {
                        model.superclass()
                                .ifPresent(superclass -> subclasses
                                        .computeIfAbsent(superclass.asInternalName(), key -> new ArrayList<>())
                                        .add(name));
                        model.interfaces()
                                .forEach(type -> subclasses
                                        .computeIfAbsent(type.asInternalName(), key -> new ArrayList<>())
                                        .add(name));
                    });
                }
            }
            return subclasses;
        }

        private Optional<MethodModel> declared(Method method) {
            return model(method.owner())
                    .flatMap(model -> model.methods().stream()
                            .filter(candidate -> candidate.methodName().equalsString(method.name())
                                    && candidate.methodType().equalsString(method.descriptor()))
                            .findFirst());
        }

        private boolean inJar(String internalName) {
            return model(internalName).isPresent();
        }

        private Optional<ClassModel> model(String internalName) {
            return classes.computeIfAbsent(internalName, name -> {
                JarEntry entry = jar.getJarEntry(name + ".class");
                if (entry == null) {
                    return Optional.empty();
                }
                try (InputStream input = jar.getInputStream(entry)) {
                    return Optional.of(ClassFile.of().parse(input.readAllBytes()));
                } catch (IOException e) {
                    throw new UncheckedIOException("Failed to read " + name + " from " + jar.getName(), e);
                } catch (IllegalArgumentException e) {
                    // Not a class file this JDK reads: the link check names it; nothing here to follow.
                    return Optional.empty();
                }
            });
        }

        private List<String> classNames() {
            return Collections.list(jar.entries()).stream()
                    .map(JarEntry::getName)
                    .filter(name -> name.endsWith(".class")
                            && !name.startsWith("META-INF/")
                            && !name.endsWith("module-info.class"))
                    .map(name -> name.substring(0, name.length() - ".class".length()))
                    .toList();
        }

        private List<String> modClasses() {
            List<String> mods = new ArrayList<>();
            for (String name : classNames()) {
                Optional<ClassModel> model = model(name);
                if (model.isPresent()
                        && !model.get().flags().has(AccessFlag.INTERFACE)
                        && model.get()
                                .findAttribute(Attributes.runtimeVisibleAnnotations())
                                .map(annotations -> annotations.annotations().stream()
                                        .map(Annotation::className)
                                        .anyMatch(type -> type.equalsString(MOD)))
                                .orElse(false)) {
                    mods.add(name);
                }
            }
            return mods;
        }

        private static String chain(Method last, Map<Method, Method> from) {
            List<String> steps = new ArrayList<>();
            Method step = last;
            while (true) {
                steps.add(step.toString());
                Method previous = from.get(step);
                if (previous == null || previous.equals(step)) {
                    break;
                }
                step = previous;
            }
            Collections.reverse(steps);
            return String.join(" -> ", steps);
        }
    }
}
