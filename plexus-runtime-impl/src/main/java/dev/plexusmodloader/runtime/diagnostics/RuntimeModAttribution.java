package dev.plexusmodloader.runtime.diagnostics;

import dev.plexusmodloader.api.diagnostics.AttributionPrecision;
import dev.plexusmodloader.api.diagnostics.ClassOwner;
import dev.plexusmodloader.api.diagnostics.FrameOwner;
import dev.plexusmodloader.api.diagnostics.MethodChange;
import dev.plexusmodloader.api.diagnostics.ModAttribution;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Path;
import java.security.CodeSource;
import java.security.ProtectionDomain;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Plexus Mod Loader's {@link ModAttribution}: a class by its defining loader and code source looked up in the {@link
 * ModAttributionIndex}, a stack frame's method by Mixin's {@code @MixinMerged} and the accepted transformation rules
 * (ADR-0055 points 2 and 3).
 *
 * <p>Error reporting calls it, so nothing here throws for a class it cannot read, and nothing loads or transforms a
 * class: a frame's class is looked up among the classes its loader already defined.
 */
public final class RuntimeModAttribution implements ModAttribution {

    /** Mixin's marker on each method it merged into a target class; {@code RUNTIME} retention in every Mixin we run. */
    static final String MIXIN_MERGED = "org.spongepowered.asm.mixin.transformer.meta.MixinMerged";

    private static final int MAX_FRAMES = 1024;
    private static final int MAX_SUMMARY_ENTRIES = 8;

    /**
     * A transformation rule that targets a method.
     *
     * @param ownerInternalName the target class, as a JVM internal name
     * @param methodName the target method's name
     * @param ruleId the rule
     * @param ownerModId the mod that owns it
     */
    public record RuleTarget(String ownerInternalName, String methodName, String ruleId, String ownerModId) {}

    private final ModAttributionIndex index;
    private final ClassLoader gameClassLoader;
    private final Function<String, Optional<String>> generatorOf;
    private final Function<String, Optional<Class<?>>> definedClass;
    private final Map<String, List<RuleTarget>> rulesByMethod;
    private final Map<String, String> loaderByMod;
    private final ClassValue<ClassOwner> owners = new ClassValue<>() {
        @Override
        protected ClassOwner computeValue(Class<?> type) {
            return attribute(type);
        }
    };

    /**
     * @param index the files and their mods
     * @param gameClassLoader the game class loader: frames of its classes are looked up through {@code definedClass},
     *     and Mixin classes are found among its resources
     * @param generatorOf the bridge transformer that generated a class of the game class loader, by binary name
     * @param definedClass a class the game class loader already defined, by binary name, without loading one
     * @param rules the accepted transformation rules
     * @param loaderByMod the loader of each loaded mod, in lower case, for a rule's owner
     */
    public RuntimeModAttribution(
            ModAttributionIndex index,
            ClassLoader gameClassLoader,
            Function<String, Optional<String>> generatorOf,
            Function<String, Optional<Class<?>>> definedClass,
            List<RuleTarget> rules,
            Map<String, String> loaderByMod) {
        this.index = Objects.requireNonNull(index, "index");
        this.gameClassLoader = gameClassLoader;
        this.generatorOf = generatorOf;
        this.definedClass = definedClass;
        Map<String, List<RuleTarget>> byMethod = new HashMap<>();
        for (RuleTarget rule : rules) {
            byMethod.computeIfAbsent(methodKey(rule.ownerInternalName(), rule.methodName()), key -> new ArrayList<>())
                    .add(rule);
        }
        byMethod.replaceAll((key, list) -> List.copyOf(list));
        this.rulesByMethod = Map.copyOf(byMethod);
        this.loaderByMod = Map.copyOf(loaderByMod);
    }

    /** The index this attribution reads. */
    public ModAttributionIndex index() {
        return index;
    }

    @Override
    public ClassOwner ownerOf(Class<?> type) {
        Objects.requireNonNull(type, "type");
        Class<?> element = type;
        while (element.isArray()) {
            element = element.getComponentType();
        }
        return element.isPrimitive() ? ClassOwner.unknown() : owners.get(element);
    }

    @Override
    public List<FrameOwner> ownersOf(Throwable error) {
        Objects.requireNonNull(error, "error");
        List<FrameOwner> frames = new ArrayList<>();
        Map<String, Optional<Class<?>>> classes = new HashMap<>();
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<Throwable> pending = new ArrayDeque<>();
        pending.add(error);
        while (!pending.isEmpty() && frames.size() < MAX_FRAMES) {
            Throwable current = pending.removeFirst();
            if (!seen.add(current)) {
                continue;
            }
            for (StackTraceElement frame : current.getStackTrace()) {
                if (frames.size() >= MAX_FRAMES) {
                    break;
                }
                Optional<Class<?>> type = classes.computeIfAbsent(
                        frame.getClassName() + '@' + frame.getClassLoaderName(), key -> frameClass(frame));
                frames.add(new FrameOwner(
                        frame,
                        type.map(this::ownerOf).orElseGet(ClassOwner::unknown),
                        changes(frame, type.orElse(null))));
            }
            if (current.getCause() != null) {
                pending.add(current.getCause());
            }
            Collections.addAll(pending, current.getSuppressed());
        }
        return List.copyOf(frames);
    }

    /**
     * One line naming the mods on {@code error}'s stack, for an error log (ADR-0055 point 5): each mod with its precision
     * and the first frame that names it, then the Mixins and rules that changed methods on the stack. The game's own
     * classes and classes no file names (Java, libraries) are left out, and so is Plexus Mod Loader below a mod already
     * named: it calls every mod, so naming it there says nothing.
     */
    public String describe(Throwable error) {
        Map<String, String> entries = new LinkedHashMap<>();
        boolean modNamed = false;
        for (FrameOwner frame : ownersOf(error)) {
            String at = frame.frame().getClassName() + "." + frame.frame().getMethodName();
            ClassOwner owner = frame.owner();
            boolean plexus = isPlexus(owner);
            if (isNamed(owner) && !(plexus && modNamed)) {
                modNamed = modNamed || !plexus;
                entries.putIfAbsent(
                        "class " + String.join("+", owner.modIds()),
                        String.join("+", owner.modIds()) + " (" + precision(owner) + ", at " + at + ")");
            } else if (owner.precision() == AttributionPrecision.GENERATED) {
                entries.putIfAbsent(
                        "generated " + at, "a class " + owner.generatedBy() + " generated (GENERATED, at " + at + ")");
            }
            for (MethodChange change : frame.changes()) {
                if (modNamed && isPlexus(change.owner())) {
                    continue;
                }
                String mods = isNamed(change.owner())
                        ? String.join("+", change.owner().modIds()) + " (" + precision(change.owner()) + ")"
                        : "an unknown mod (UNKNOWN)";
                String how = change.kind() == MethodChange.Kind.MIXIN ? "Mixin " : "rule ";
                entries.putIfAbsent(
                        "change " + change.source() + " " + at,
                        mods + " through " + how + change.source() + " in " + at);
            }
        }
        if (entries.isEmpty()) {
            return "no mod is on the stack (only the game, Java, or files Plexus Mod Loader did not load)";
        }
        List<String> shown = new ArrayList<>(entries.values());
        String more =
                shown.size() > MAX_SUMMARY_ENTRIES ? ", and " + (shown.size() - MAX_SUMMARY_ENTRIES) + " more" : "";
        return "mods on the stack: "
                + String.join(", ", shown.subList(0, Math.min(shown.size(), MAX_SUMMARY_ENTRIES)))
                + more;
    }

    private static boolean isPlexus(ClassOwner owner) {
        return owner.modIds().equals(List.of("plexus"));
    }

    private static boolean isNamed(ClassOwner owner) {
        return (owner.precision() == AttributionPrecision.EXACT || owner.precision() == AttributionPrecision.FILE)
                && !owner.modIds().equals(List.of("minecraft"));
    }

    private static String precision(ClassOwner owner) {
        return owner.precision().name();
    }

    private ClassOwner attribute(Class<?> type) {
        if (gameClassLoader != null && type.getClassLoader() == gameClassLoader) {
            Optional<String> generator = generatorOf.apply(type.getName());
            if (generator.isPresent()) {
                return new ClassOwner(AttributionPrecision.GENERATED, List.of(), "", "", generator.get());
            }
        }
        ProtectionDomain domain = type.getProtectionDomain();
        CodeSource source = domain == null ? null : domain.getCodeSource();
        if (source == null) {
            return ClassOwner.unknown();
        }
        return index.find(source.getLocation())
                .map(RuntimeModAttribution::owner)
                .orElseGet(ClassOwner::unknown);
    }

    private static ClassOwner owner(ModAttributionIndex.IndexedFile file) {
        AttributionPrecision precision = switch (file.modIds().size()) {
            case 0 -> AttributionPrecision.UNKNOWN;
            case 1 -> AttributionPrecision.EXACT;
            default -> AttributionPrecision.FILE;
        };
        return new ClassOwner(precision, file.modIds(), file.loader(), file.installedFile(), "");
    }

    /**
     * The class of {@code frame} that its loader already defined: the game class loader's own, or one of the loader that
     * holds Plexus Mod Loader. Other loaders' classes are not looked up.
     */
    private Optional<Class<?>> frameClass(StackTraceElement frame) {
        String loaderName = frame.getClassLoaderName();
        try {
            if (gameClassLoader != null && Objects.equals(loaderName, gameClassLoader.getName())) {
                return definedClass.apply(frame.getClassName());
            }
            ClassLoader ownLoader = RuntimeModAttribution.class.getClassLoader();
            if (ownLoader != null && Objects.equals(loaderName, ownLoader.getName())) {
                return Optional.of(Class.forName(frame.getClassName(), false, ownLoader));
            }
        } catch (ClassNotFoundException | LinkageError e) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    private List<MethodChange> changes(StackTraceElement frame, Class<?> type) {
        List<MethodChange> changes = new ArrayList<>();
        if (type != null) {
            for (String mixin : mergedMixins(type, frame.getMethodName())) {
                changes.add(new MethodChange(MethodChange.Kind.MIXIN, mixin, mixinOwner(mixin)));
            }
        }
        String internalName = frame.getClassName().replace('.', '/');
        for (RuleTarget rule : rulesByMethod.getOrDefault(methodKey(internalName, frame.getMethodName()), List.of())) {
            String loader = loaderByMod.getOrDefault(rule.ownerModId(), "");
            changes.add(new MethodChange(
                    MethodChange.Kind.TRANSFORMATION_RULE,
                    rule.ruleId(),
                    new ClassOwner(AttributionPrecision.EXACT, List.of(rule.ownerModId()), loader, "", "")));
        }
        return changes;
    }

    /** The Mixin classes named by {@code @MixinMerged} on the methods of {@code type} called {@code methodName}. */
    static List<String> mergedMixins(Class<?> type, String methodName) {
        Method[] methods;
        try {
            methods = type.getDeclaredMethods();
        } catch (LinkageError | SecurityException e) {
            // A method's parameter type cannot be resolved: the class's methods cannot be read here.
            return List.of();
        }
        List<String> mixins = new ArrayList<>();
        for (Method method : methods) {
            if (!method.getName().equals(methodName)) {
                continue;
            }
            Annotation[] annotations;
            try {
                annotations = method.getDeclaredAnnotations();
            } catch (LinkageError | java.lang.annotation.AnnotationFormatError | RuntimeException e) {
                // An annotation whose class file cannot be parsed; the method's other annotations are lost with it.
                continue;
            }
            for (Annotation annotation : annotations) {
                if (annotation.annotationType().getName().equals(MIXIN_MERGED)) {
                    mixinName(annotation).filter(name -> !mixins.contains(name)).ifPresent(mixins::add);
                }
            }
        }
        return mixins;
    }

    private static Optional<String> mixinName(Annotation annotation) {
        try {
            Object value = annotation.annotationType().getMethod("mixin").invoke(annotation);
            return value instanceof String name && !name.isEmpty() ? Optional.of(name) : Optional.empty();
        } catch (ReflectiveOperationException | RuntimeException e) {
            return Optional.empty();
        }
    }

    /**
     * The owner of a Mixin class (binary name), from the file its class file is in; Mixin classes are never defined as
     * classes. Reads a resource of the game class loader, so call it outside class loading.
     */
    public ClassOwner mixinOwner(String mixin) {
        if (gameClassLoader == null) {
            return ClassOwner.unknown();
        }
        String resource = mixin.replace('.', '/') + ".class";
        URL url;
        try {
            url = gameClassLoader.getResource(resource);
        } catch (RuntimeException e) {
            return ClassOwner.unknown();
        }
        return fileOfResource(url, resource)
                .flatMap(index::find)
                .map(RuntimeModAttribution::owner)
                .orElseGet(ClassOwner::unknown);
    }

    /** The jar or directory a class file {@code url} was found in. */
    static Optional<Path> fileOfResource(URL url, String resource) {
        if (url == null) {
            return Optional.empty();
        }
        try {
            if ("jar".equalsIgnoreCase(url.getProtocol())) {
                String spec = url.getFile();
                int separator = spec.indexOf("!/");
                if (separator < 0) {
                    return Optional.empty();
                }
                return ModAttributionIndex.pathOf(new URI(spec.substring(0, separator)).toURL());
            }
            if ("file".equalsIgnoreCase(url.getProtocol())) {
                Optional<Path> classFile = ModAttributionIndex.pathOf(url);
                int depth = resource.split("/").length;
                return classFile.map(path -> {
                    Path root = path;
                    for (int i = 0; i < depth && root != null; i++) {
                        root = root.getParent();
                    }
                    return root;
                });
            }
        } catch (URISyntaxException | MalformedURLException | IllegalArgumentException e) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    private static String methodKey(String ownerInternalName, String methodName) {
        return ownerInternalName + '#' + methodName;
    }
}
