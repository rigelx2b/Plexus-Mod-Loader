package dev.polymodloader.compat.fabric.mixin;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.polymodloader.api.runtime.GameSide;
import dev.polymodloader.compat.bridge.GameClassBytes;
import dev.polymodloader.compat.bridge.HostedLaunch;
import dev.polymodloader.compat.bridge.InjectionPointReplacement;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.Attribute;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.TypeKind;
import java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.NewObjectInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.lang.reflect.AccessFlag;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;

/**
 * Fabric mods' mixins on a host loader's patched game (ADR-0021 G8). Under MinecraftForge the Fabric mods' mixins apply
 * to Forge's patched classes, where some vanilla calls they inject at, or members they use, are gone. Mixin stops the
 * game when a required injection finds nothing, and when one mixin of a class fails it applies none of that class's
 * other mixins either, so one such mixin would take other mods' mixins on the same class with it. Before Mixin starts,
 * this compares each mixin of the loaded Fabric mods with the vanilla class and the class the host patched:
 *
 * <ul>
 *   <li>A mixin whose {@code @Shadow}, {@code @Overwrite}, {@code @Accessor} or {@code @Invoker} member is in the vanilla
 *       class but not in the patched one is left out of its configuration ({@link #config}), and reported ({@code
 *       POLY-COMPAT-138}); Mixin would fail on it.
 *   <li>An injection at a call, field access or object creation that the patch removed moves to where the host says
 *       its patch put the same point ({@link InjectionPointReplacement}), or is reported as not running.
 *   <li>An {@code @Inject} handler written for a method whose parameters the patch changed would fail Mixin's
 *       descriptor check ("Invalid descriptor"), and with it every other mod's mixin on that class. When the patch only
 *       added parameters, the handler stays as a plain method and a bridge with the patched parameters carries the
 *       injection and passes the original ones on ({@link Bridge}); otherwise that injection is taken out. Both are
 *       reported.
 *   <li>A member a mixin adds or accesses that the patch added or changed too (an accessor Forge's own method
 *       implements, a method both add, an accessor of a field whose type changed) is handled member by member, so the
 *       rest of the mixin applies ({@link HostAddedMembers}).
 *   <li>A local an injection captures by name ({@code @Local}) that the patch renamed is captured under its patched
 *       name and type ({@link HostRenamedLocals}).
 * </ul>
 *
 * <p>Every injector of those mixins becomes optional ({@code require = 0}) and local variable capture becomes soft
 * ({@code CAPTURE_FAILHARD} to {@code CAPTURE_FAILSOFT}): an injection that finds nothing in the patched class, also one
 * the comparison cannot see (expressions, slices), is skipped instead of stopping the game or the class's other mixins.
 * Mixin reads the changed classes and configurations through {@link #apply} and {@link #config}. Without a host nothing
 * changes: Fabric mods run against the vanilla game as under Fabric Loader.
 */
final class HostPatchAdjustments {

    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
    static final String SHADOW = "Lorg/spongepowered/asm/mixin/Shadow;";
    static final String OVERWRITE = "Lorg/spongepowered/asm/mixin/Overwrite;";
    static final String ACCESSOR = "Lorg/spongepowered/asm/mixin/gen/Accessor;";
    static final String INVOKER = "Lorg/spongepowered/asm/mixin/gen/Invoker;";
    private static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    private static final String AT = "Lorg/spongepowered/asm/mixin/injection/At;";
    private static final String LOCAL_CAPTURE = "Lorg/spongepowered/asm/mixin/injection/callback/LocalCapture;";
    static final Set<String> INJECTORS = Set.of(
            INJECT,
            "Lorg/spongepowered/asm/mixin/injection/Redirect;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyArg;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyArgs;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyVariable;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyConstant;",
            "Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;",
            "Lcom/llamalad7/mixinextras/injector/WrapWithCondition;",
            "Lcom/llamalad7/mixinextras/injector/v2/WrapWithCondition;",
            "Lcom/llamalad7/mixinextras/injector/ModifyExpressionValue;",
            "Lcom/llamalad7/mixinextras/injector/ModifyReturnValue;",
            "Lcom/llamalad7/mixinextras/injector/ModifyReceiver;",
            "Lcom/llamalad7/mixinextras/injector/wrapmethod/WrapMethod;");
    private static final Set<String> CHECKED_POINTS = Set.of("INVOKE", "INVOKE_ASSIGN", "FIELD", "NEW");

    /**
     * A reported change, for the log: {@code code} is its error code, {@code limited} whether part of the mod does not
     * work as under Fabric Loader.
     */
    record Finding(
            String modId, String config, String mixin, String reason, boolean leftOut, String code, boolean limited) {

        /** A {@code POLY-COMPAT-138} finding: part of the mod does not run. */
        Finding(String modId, String config, String mixin, String reason, boolean leftOut) {
            this(modId, config, mixin, reason, leftOut, "POLY-COMPAT-138", true);
        }
    }

    /** An {@code @At} target in one handler's injector that moves to the host's replacement. */
    private record Retarget(String handler, String descriptor, String replaced, String replacement) {}

    /**
     * An {@code @Inject} handler ({@code handler} {@code descriptor}) whose target method the patch gave more
     * parameters: the bridge {@code bridgeDescriptor} takes the patched method's parameters followed by the handler's
     * own {@code CallbackInfo} and captured locals, and passes on the ones the handler was written for. {@code
     * positions} holds, for each target parameter of the handler, its index among the patched method's parameters.
     */
    private record Bridge(String handler, String descriptor, String bridgeDescriptor, List<Integer> positions) {}

    /** An injection whose handler cannot match the patched method; its injector annotation is removed. */
    private record TakenOut(String handler, String descriptor) {}

    private static final String BRIDGE_PREFIX = "poly$hostParameters$";
    private static final Set<String> CALLBACK_INFOS = Set.of(
            "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;",
            "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;");

    static final HostPatchAdjustments NONE = new HostPatchAdjustments(
            Set.of(), Map.of(), Map.of(), Map.of(), Map.of(), List.of(), HostAddedMembers.NONE, HostRenamedLocals.NONE);

    /** Every mixin class of the checked configurations (internal names). */
    private final Set<String> mixins;

    private final Map<String, List<Retarget>> retargets;
    private final Map<String, List<Bridge>> bridges;
    private final Map<String, List<TakenOut>> takenOut;
    /** Per configuration, the entries ({@code mixins}, {@code server}, {@code client} values) left out. */
    private final Map<String, Set<String>> leftOut;

    private final List<Finding> findings;

    /** Mixin members that meet a member the patch added or changed ({@link HostAddedMembers}). */
    private final HostAddedMembers members;

    /** {@code @Local} captures of locals the patch renamed ({@link HostRenamedLocals}). */
    private final HostRenamedLocals locals;

    private HostPatchAdjustments(
            Set<String> mixins,
            Map<String, List<Retarget>> retargets,
            Map<String, List<Bridge>> bridges,
            Map<String, List<TakenOut>> takenOut,
            Map<String, Set<String>> leftOut,
            List<Finding> findings,
            HostAddedMembers members,
            HostRenamedLocals locals) {
        this.mixins = mixins;
        this.retargets = retargets;
        this.bridges = bridges;
        this.takenOut = takenOut;
        this.leftOut = leftOut;
        this.findings = findings;
        this.members = members;
        this.locals = locals;
    }

    List<Finding> findings() {
        return findings;
    }

    /**
     * Compares the mixins of the configurations in {@code configToMod} (read from each mod's jar in {@code modJars}) with
     * {@code vanilla} and {@code patched}, the game's classes before and after {@code host}'s patch.
     */
    static HostPatchAdjustments plan(
            HostedLaunch host,
            GameSide side,
            Map<String, String> configToMod,
            Map<String, Path> modJars,
            Function<String, Optional<byte[]>> vanilla,
            GameClassBytes patched) {
        if (!host.isHosted() || configToMod.isEmpty()) {
            return NONE;
        }
        Classes classes = new Classes(vanilla, patched);
        Set<String> mixins = new HashSet<>();
        Map<String, List<Retarget>> retargets = new HashMap<>();
        Map<String, List<Bridge>> bridges = new HashMap<>();
        Map<String, List<TakenOut>> takenOut = new HashMap<>();
        Map<String, Set<String>> leftOut = new HashMap<>();
        List<Finding> findings = new ArrayList<>();
        HostAddedMembers.Planner members = new HostAddedMembers.Planner(host, classes);
        HostRenamedLocals.Planner locals = new HostRenamedLocals.Planner(host, classes);
        for (Map.Entry<String, String> entry : configToMod.entrySet()) {
            String config = entry.getKey();
            String modId = entry.getValue();
            Path jar = modJars.get(modId);
            if (jar == null) {
                continue;
            }
            try (JarFile file = new JarFile(jar.toFile())) {
                for (Map.Entry<String, String> mixin :
                        mixinClasses(file, config, side).entrySet()) {
                    byte[] bytes = read(file, mixin.getValue() + ".class");
                    if (bytes == null) {
                        continue;
                    }
                    mixins.add(mixin.getValue());
                    ClassModel model = ClassFile.of().parse(bytes);
                    Optional<String> missing = missingMember(model, host, classes);
                    if (missing.isPresent()) {
                        leftOut.computeIfAbsent(config, name -> new HashSet<>()).add(mixin.getKey());
                        findings.add(new Finding(modId, config, mixin.getValue(), missing.get(), true));
                        continue;
                    }
                    List<Finding> memberFindings =
                            members.check(modId, config, model, overwriteNeedsAnnotation(file, config));
                    if (memberFindings.stream().anyMatch(Finding::leftOut)) {
                        leftOut.computeIfAbsent(config, name -> new HashSet<>()).add(mixin.getKey());
                        findings.addAll(memberFindings);
                        continue;
                    }
                    findings.addAll(memberFindings);
                    List<Finding> localFindings = locals.check(modId, config, model);
                    List<Injection> injections = injections(model, host, classes);
                    // An injection already reported as not running is not reported again for its @Local.
                    for (Finding local : localFindings) {
                        String where =
                                local.reason().substring(0, local.reason().indexOf(": "));
                        if (!local.limited()
                                || injections.stream()
                                        .noneMatch(
                                                injection -> injection.reason().startsWith(where + " ")
                                                        || injection.reason().startsWith(where + ":"))) {
                            findings.add(local);
                        }
                    }
                    for (Injection injection : injections) {
                        if (injection.retarget() != null) {
                            retargets
                                    .computeIfAbsent(mixin.getValue(), name -> new ArrayList<>())
                                    .add(injection.retarget());
                        }
                        if (injection.bridge() != null) {
                            bridges.computeIfAbsent(mixin.getValue(), name -> new ArrayList<>())
                                    .add(injection.bridge());
                        }
                        if (injection.takenOut() != null) {
                            takenOut.computeIfAbsent(mixin.getValue(), name -> new ArrayList<>())
                                    .add(injection.takenOut());
                        }
                        findings.add(new Finding(modId, config, mixin.getValue(), injection.reason(), false));
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException("Failed to read " + jar + " for its Mixin configuration", e);
            }
        }
        return new HostPatchAdjustments(
                Set.copyOf(mixins),
                Map.copyOf(retargets),
                Map.copyOf(bridges),
                Map.copyOf(takenOut),
                Map.copyOf(leftOut),
                List.copyOf(findings),
                members.build(),
                locals.build());
    }

    /** {@code bytes} of class {@code className} as Mixin reads it: a checked mixin with its changes, others as they are. */
    byte[] apply(String className, byte[] bytes) {
        String internalName = className.replace('.', '/');
        if (!mixins.contains(internalName)) {
            return bytes;
        }
        bytes = members.apply(internalName, bytes);
        List<Retarget> own = retargets.getOrDefault(internalName, List.of());
        List<Bridge> ownBridges = bridges.getOrDefault(internalName, List.of());
        List<TakenOut> ownTakenOut = takenOut.getOrDefault(internalName, List.of());
        ClassFile classFile = ClassFile.of();
        ClassModel model = classFile.parse(bytes);
        ClassTransform transform = (builder, element) -> {
            if (element instanceof MethodModel method) {
                List<Retarget> handlers = own.stream()
                        .filter(retarget -> method.methodName().equalsString(retarget.handler())
                                && method.methodType().equalsString(retarget.descriptor()))
                        .toList();
                Optional<Bridge> bridge = ownBridges.stream()
                        .filter(candidate -> method.methodName().equalsString(candidate.handler())
                                && method.methodType().equalsString(candidate.descriptor()))
                        .findFirst();
                boolean withoutInject = bridge.isPresent()
                        || ownTakenOut.stream()
                                .anyMatch(candidate -> method.methodName().equalsString(candidate.handler())
                                        && method.methodType().equalsString(candidate.descriptor()));
                builder.transformMethod(method, (methodBuilder, methodElement) -> {
                    if (methodElement instanceof RuntimeVisibleAnnotationsAttribute attribute) {
                        methodBuilder.with(RuntimeVisibleAnnotationsAttribute.of(attribute.annotations().stream()
                                .filter(annotation -> !withoutInject
                                        || !annotation.className().equalsString(INJECT))
                                .map(annotation -> adjust(annotation, handlers))
                                .toList()));
                    } else {
                        methodBuilder.with(methodElement);
                    }
                });
                bridge.ifPresent(present -> {
                    Annotation inject = annotation(method.attributes(), INJECT).orElseThrow();
                    bridgeMethod(builder, model, method, present, adjust(inject, handlers));
                });
            } else {
                builder.with(element);
            }
        };
        return locals.apply(internalName, classFile.transformClass(model, transform));
    }

    /**
     * Adds {@code bridge}'s method: the patched method's parameters, then the handler's {@code CallbackInfo} and
     * captured locals; it calls {@code handler} with the parameters it was written for, and carries {@code inject}.
     */
    private static void bridgeMethod(
            java.lang.classfile.ClassBuilder builder,
            ClassModel mixin,
            MethodModel handler,
            Bridge bridge,
            Annotation inject) {
        MethodTypeDesc handlerType = MethodTypeDesc.ofDescriptor(bridge.descriptor());
        MethodTypeDesc bridgeType = MethodTypeDesc.ofDescriptor(bridge.bridgeDescriptor());
        int flags = handler.flags().flagsMask();
        boolean isStatic = (flags & ClassFile.ACC_STATIC) != 0;
        boolean isInterface = mixin.flags().has(AccessFlag.INTERFACE);
        ClassDesc owner = mixin.thisClass().asSymbol();
        int patchedCount = bridgeType.parameterCount()
                - (handlerType.parameterCount() - bridge.positions().size());
        builder.withMethod(BRIDGE_PREFIX + handler.methodName().stringValue(), bridgeType, flags, method -> {
            method.with(RuntimeVisibleAnnotationsAttribute.of(inject));
            method.withCode(code -> {
                int[] slots = new int[bridgeType.parameterCount()];
                int slot = isStatic ? 0 : 1;
                for (int index = 0; index < slots.length; index++) {
                    slots[index] = slot;
                    slot += TypeKind.from(bridgeType.parameterType(index)).slotSize();
                }
                if (!isStatic) {
                    code.aload(0);
                }
                for (int index = 0; index < handlerType.parameterCount(); index++) {
                    int from = index < bridge.positions().size()
                            ? bridge.positions().get(index)
                            : patchedCount + index - bridge.positions().size();
                    code.loadLocal(TypeKind.from(bridgeType.parameterType(from)), slots[from]);
                }
                if (isStatic) {
                    code.invokestatic(owner, handler.methodName().stringValue(), handlerType, isInterface);
                } else {
                    code.invokespecial(owner, handler.methodName().stringValue(), handlerType, isInterface);
                }
                code.return_();
            });
        });
    }

    /**
     * {@code bytes} of class {@code className} as the game loads it, after Mixin: a mixin interface whose accessor
     * cannot work on the patched game answers it with a diagnostic ({@link HostAddedMembers#runtime}).
     */
    byte[] runtime(String className, byte[] bytes) {
        return members.runtime(className, bytes);
    }

    /** The configuration resource {@code name} without the mixins left out, or empty when it is unchanged. */
    Optional<byte[]> config(String name, byte[] bytes) {
        Set<String> removed = leftOut.get(name);
        if (removed == null) {
            return Optional.empty();
        }
        JsonObject root = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8))
                .getAsJsonObject();
        for (String section : List.of("mixins", "server", "client")) {
            if (root.get(section) instanceof JsonArray array) {
                JsonArray kept = new JsonArray();
                for (JsonElement element : array) {
                    if (!removed.contains(element.getAsString())) {
                        kept.add(element);
                    }
                }
                root.add(section, kept);
            }
        }
        return Optional.of(new Gson().toJson(root).getBytes(StandardCharsets.UTF_8));
    }

    /** An injector: optional, soft local capture, and its moved {@code @At} targets. */
    private static Annotation adjust(Annotation annotation, List<Retarget> retargets) {
        String type = annotation.className().stringValue();
        if (!INJECTORS.contains(type)) {
            return annotation;
        }
        List<AnnotationElement> elements = new ArrayList<>();
        for (AnnotationElement element : annotation.elements()) {
            String name = element.name().stringValue();
            if (name.equals("require")) {
                continue;
            }
            AnnotationValue value = element.value();
            if (name.equals("locals")
                    && value instanceof AnnotationValue.OfEnum capture
                    && capture.className().equalsString(LOCAL_CAPTURE)
                    && capture.constantName().equalsString("CAPTURE_FAILHARD")) {
                value = AnnotationValue.ofEnum(capture.classSymbol(), "CAPTURE_FAILSOFT");
            }
            for (Retarget retarget : retargets) {
                value = retarget(value, retarget.replaced(), retarget.replacement());
            }
            elements.add(AnnotationElement.of(name, value));
        }
        elements.add(AnnotationElement.ofInt("require", 0));
        return Annotation.of(annotation.classSymbol(), elements);
    }

    private static AnnotationValue retarget(AnnotationValue value, String replaced, String replacement) {
        if (value instanceof AnnotationValue.OfArray array) {
            return AnnotationValue.ofArray(array.values().stream()
                    .map(item -> retarget(item, replaced, replacement))
                    .toList());
        }
        if (!(value instanceof AnnotationValue.OfAnnotation nested)) {
            return value;
        }
        Annotation at = nested.annotation();
        List<AnnotationElement> elements = new ArrayList<>();
        for (AnnotationElement element : at.elements()) {
            if (at.className().equalsString(AT)
                    && element.name().equalsString("target")
                    && element.value() instanceof AnnotationValue.OfString target
                    && target.stringValue().equals(replaced)) {
                elements.add(AnnotationElement.ofString("target", replacement));
            } else {
                elements.add(AnnotationElement.of(
                        element.name().stringValue(), retarget(element.value(), replaced, replacement)));
            }
        }
        return AnnotationValue.ofAnnotation(Annotation.of(at.classSymbol(), elements));
    }

    /** The mixin classes of {@code config} for {@code side}: entry as written in the file, to internal name. */
    private static Map<String, String> mixinClasses(JarFile file, String config, GameSide side) throws IOException {
        byte[] bytes = read(file, config);
        if (bytes == null) {
            return Map.of();
        }
        JsonObject root;
        try {
            JsonElement parsed = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
            if (!(parsed instanceof JsonObject object) || !object.has("package")) {
                return Map.of();
            }
            root = object;
        } catch (JsonParseException e) {
            return Map.of();
        }
        String packagePath = root.get("package").getAsString().replace('.', '/');
        Map<String, String> classes = new LinkedHashMap<>();
        for (String section : List.of("mixins", side == GameSide.CLIENT ? "client" : "server")) {
            if (root.get(section) instanceof JsonArray array) {
                for (JsonElement element : array) {
                    classes.put(
                            element.getAsString(),
                            packagePath + "/" + element.getAsString().replace('.', '/'));
                }
            }
        }
        return classes;
    }

    /** Whether configuration {@code config} sets {@code overwrites.requireAnnotations} (Mixin's default is false). */
    private static boolean overwriteNeedsAnnotation(JarFile file, String config) throws IOException {
        byte[] bytes = read(file, config);
        if (bytes == null) {
            return false;
        }
        try {
            return JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)) instanceof JsonObject root
                    && root.get("overwrites") instanceof JsonObject overwrites
                    && overwrites.get("requireAnnotations") instanceof JsonElement value
                    && value.isJsonPrimitive()
                    && value.getAsBoolean();
        } catch (JsonParseException e) {
            return false;
        }
    }

    private static byte[] read(JarFile file, String path) throws IOException {
        ZipEntry entry = file.getEntry(path);
        if (entry == null) {
            return null;
        }
        try (InputStream input = file.getInputStream(entry)) {
            return input.readAllBytes();
        }
    }

    /** The first member the mixin needs that the patch removed from one of its targets, described. */
    private static Optional<String> missingMember(ClassModel mixin, HostedLaunch host, Classes classes) {
        for (String targetName : mixinTargets(mixin)) {
            Optional<ClassModel> vanilla = classes.vanilla(targetName);
            Optional<ClassModel> patched = classes.patched(targetName);
            if (vanilla.isEmpty() || patched.isEmpty()) {
                continue;
            }
            for (FieldModel field : mixin.fields()) {
                if (has(field.attributes(), SHADOW)) {
                    String name = field.fieldName().stringValue();
                    if (hasField(vanilla.get(), name) && !hasField(patched.get(), name)) {
                        return Optional.of(removed(host, targetName, "field " + name, "@Shadow"));
                    }
                }
            }
            for (MethodModel method : mixin.methods()) {
                String name = method.methodName().stringValue();
                String descriptor = method.methodType().stringValue();
                if (has(method.attributes(), SHADOW) || has(method.attributes(), OVERWRITE)) {
                    String target = name.startsWith("shadow$") ? name.substring("shadow$".length()) : name;
                    if (hasMethod(vanilla.get(), target, descriptor) && !hasMethod(patched.get(), target, descriptor)) {
                        return Optional.of(removed(
                                host,
                                targetName,
                                "method " + target + descriptor,
                                has(method.attributes(), SHADOW) ? "@Shadow" : "@Overwrite"));
                    }
                }
                Optional<Annotation> accessor = annotation(method.attributes(), ACCESSOR);
                if (accessor.isPresent()) {
                    String field = value(accessor.get()).orElse(accessorName(name));
                    if (hasField(vanilla.get(), field) && !hasField(patched.get(), field)) {
                        return Optional.of(removed(host, targetName, "field " + field, "@Accessor"));
                    }
                }
                Optional<Annotation> invoker = annotation(method.attributes(), INVOKER);
                if (invoker.isPresent()) {
                    String target = value(invoker.get()).orElse(invokerName(name));
                    if (hasMethod(vanilla.get(), target, null) && !hasMethod(patched.get(), target, null)) {
                        return Optional.of(removed(host, targetName, "method " + target, "@Invoker"));
                    }
                }
            }
        }
        return Optional.empty();
    }

    private static String removed(HostedLaunch host, String targetName, String member, String use) {
        return "its " + use + " " + member + " of " + targetName + " is not in the game as " + host.hostName()
                + " patches it, so this mixin is left out";
    }

    /** An injection the patch changed: the reason, and where it moves or how it is changed, if at all. */
    private record Injection(String reason, Retarget retarget, Bridge bridge, TakenOut takenOut) {

        Injection(String reason, Retarget retarget) {
            this(reason, retarget, null, null);
        }
    }

    private static List<Injection> injections(ClassModel mixin, HostedLaunch host, Classes classes) {
        List<Injection> found = new ArrayList<>();
        for (String targetName : mixinTargets(mixin)) {
            Optional<ClassModel> vanilla = classes.vanilla(targetName);
            Optional<ClassModel> patched = classes.patched(targetName);
            if (vanilla.isEmpty() || patched.isEmpty()) {
                continue;
            }
            for (MethodModel handler : mixin.methods()) {
                for (Annotation injector : annotations(handler.attributes())) {
                    String type = injector.className().stringValue();
                    if (INJECTORS.contains(type)) {
                        injection(handler, type, injector, targetName, vanilla.get(), patched.get(), host)
                                .ifPresent(found::add);
                    }
                }
            }
        }
        return found;
    }

    private static Optional<Injection> injection(
            MethodModel handler,
            String type,
            Annotation injector,
            String targetName,
            ClassModel vanilla,
            ClassModel patched,
            HostedLaunch host) {
        List<String> selectors = new ArrayList<>();
        List<String[]> points = new ArrayList<>();
        for (AnnotationElement element : injector.elements()) {
            if (element.name().equalsString("method")) {
                strings(element.value(), selectors);
            } else if (element.name().equalsString("at")) {
                points(element.value(), points);
            }
        }
        String simple = type.substring(type.lastIndexOf('/') + 1, type.length() - 1);
        for (String selector : selectors) {
            String name = selector.replaceFirst("^L[^;]+;", "");
            String descriptor = name.contains("(") ? name.substring(name.indexOf('(')) : null;
            name = descriptor == null ? name : name.substring(0, name.indexOf('('));
            if (name.contains("*") || name.startsWith("/") || name.contains(".")) {
                continue;
            }
            List<MethodModel> before = methods(vanilla, name, descriptor);
            List<MethodModel> after = methods(patched, name, descriptor);
            if (before.isEmpty()) {
                continue;
            }
            String where = "@" + simple + " " + handler.methodName().stringValue() + " into " + targetName + "." + name;
            if (after.isEmpty()) {
                return Optional.of(new Injection(
                        where + ": that method is not in the game as " + host.hostName()
                                + " patches it; this injection does not run",
                        null));
            }
            if (type.equals(INJECT) && descriptor == null && before.size() == 1 && after.size() == 1) {
                Optional<Injection> changed =
                        changedParameters(handler, where, before.getFirst(), after.getFirst(), host);
                if (changed.isPresent()) {
                    return changed;
                }
            }
            for (String[] point : points) {
                if (point[1] == null || !CHECKED_POINTS.contains(point[0])) {
                    continue;
                }
                boolean inVanilla = before.stream().anyMatch(method -> contains(method, point[1]));
                boolean inPatched = after.stream().anyMatch(method -> contains(method, point[1]));
                if (!inVanilla || inPatched) {
                    continue;
                }
                String method = name;
                Optional<InjectionPointReplacement> replacement = host.injectionPointReplacements().stream()
                        .filter(candidate -> candidate.targetClass().equals(targetName)
                                && candidate.method().equals(method)
                                && candidate.replaced().equals(point[1]))
                        .filter(candidate -> after.stream().anyMatch(found -> contains(found, candidate.replacement())))
                        .findFirst();
                if (replacement.isPresent()) {
                    return Optional.of(new Injection(
                            where + " at " + point[1] + ": " + host.hostName() + " patches that call to "
                                    + replacement.get().replacement() + ", where it now applies",
                            new Retarget(
                                    handler.methodName().stringValue(),
                                    handler.methodType().stringValue(),
                                    point[1],
                                    replacement.get().replacement())));
                }
                return Optional.of(new Injection(
                        where + " at " + point[0] + " " + point[1] + ": " + host.hostName()
                                + "'s patch removed that " + point[0].toLowerCase(Locale.ROOT)
                                + " there; this injection does not run",
                        null));
            }
        }
        return Optional.empty();
    }

    /**
     * An {@code @Inject} handler written for {@code vanilla}'s parameters, on a target the patch gave other parameters
     * ({@code patched}): a bridge when the patch only added parameters, else the injection is taken out. Empty when the
     * handler takes no target parameters (Mixin accepts it as it is) or was not written for the vanilla ones.
     */
    private static Optional<Injection> changedParameters(
            MethodModel handler, String where, MethodModel vanilla, MethodModel patched, HostedLaunch host) {
        MethodTypeDesc vanillaType = vanilla.methodTypeSymbol();
        MethodTypeDesc patchedType = patched.methodTypeSymbol();
        MethodTypeDesc handlerType = handler.methodTypeSymbol();
        int count = vanillaType.parameterCount();
        if (vanillaType.equals(patchedType)
                || !handlerType.returnType().equals(ConstantDescs.CD_void)
                || handlerType.parameterCount() <= count
                || !CALLBACK_INFOS.contains(handlerType.parameterType(count).descriptorString())
                || count == 0) {
            return Optional.empty();
        }
        for (int index = 0; index < count; index++) {
            if (!handlerType.parameterType(index).equals(vanillaType.parameterType(index))) {
                return Optional.empty();
            }
        }
        String handlerName = handler.methodName().stringValue();
        String handlerDescriptor = handlerType.descriptorString();
        String change = host.hostName() + " patches that method from " + vanillaType.descriptorString() + " to "
                + patchedType.descriptorString();
        List<Integer> positions = new ArrayList<>();
        int next = 0;
        for (int index = 0; index < count && next <= patchedType.parameterCount(); index++) {
            while (next < patchedType.parameterCount()
                    && !patchedType.parameterType(next).equals(vanillaType.parameterType(index))) {
                next++;
            }
            if (next < patchedType.parameterCount()) {
                positions.add(next++);
            } else {
                next++;
            }
        }
        if (positions.size() < count || !vanillaType.returnType().equals(patchedType.returnType())) {
            return Optional.of(new Injection(
                    where + ": " + change
                            + ", which the handler's parameters do not match; this injection does not run",
                    null,
                    null,
                    new TakenOut(handlerName, handlerDescriptor)));
        }
        List<ClassDesc> bridgeParameters = new ArrayList<>(patchedType.parameterList());
        bridgeParameters.addAll(handlerType.parameterList().subList(count, handlerType.parameterCount()));
        MethodTypeDesc bridgeType = MethodTypeDesc.of(ConstantDescs.CD_void, bridgeParameters);
        return Optional.of(new Injection(
                where + ": " + change + "; the injection runs with the patched parameters and passes the handler the"
                        + " ones it was written for",
                null,
                new Bridge(handlerName, handlerDescriptor, bridgeType.descriptorString(), List.copyOf(positions)),
                null));
    }

    static List<MethodModel> methods(ClassModel target, String name, String descriptor) {
        return target.methods().stream()
                .filter(method -> method.methodName().equalsString(name)
                        && (descriptor == null || method.methodType().equalsString(descriptor)))
                .toList();
    }

    private static boolean hasField(ClassModel target, String name) {
        return target.fields().stream().anyMatch(field -> field.fieldName().equalsString(name));
    }

    private static boolean hasMethod(ClassModel target, String name, String descriptor) {
        return !methods(target, name, descriptor).isEmpty();
    }

    /** The field an {@code @Accessor} without a value names: {@code getFoo}, {@code isFoo}, {@code setFoo} give {@code foo}. */
    static String accessorName(String method) {
        for (String prefix : List.of("get", "is", "set")) {
            if (method.startsWith(prefix) && method.length() > prefix.length()) {
                return decapitalize(method.substring(prefix.length()));
            }
        }
        return method;
    }

    /** The method an {@code @Invoker} without a value names: {@code callFoo}, {@code invokeFoo} give {@code foo}. */
    static String invokerName(String method) {
        for (String prefix : List.of("call", "invoke")) {
            if (method.startsWith(prefix) && method.length() > prefix.length()) {
                return decapitalize(method.substring(prefix.length()));
            }
        }
        return method;
    }

    private static String decapitalize(String name) {
        return Character.toLowerCase(name.charAt(0)) + name.substring(1);
    }

    static List<String> mixinTargets(ClassModel mixin) {
        List<String> targets = new ArrayList<>();
        annotation(mixin.attributes(), MIXIN).ifPresent(annotation -> {
            for (AnnotationElement element : annotation.elements()) {
                if (element.value() instanceof AnnotationValue.OfArray array) {
                    for (AnnotationValue value : array.values()) {
                        if (value instanceof AnnotationValue.OfClass type) {
                            String descriptor = type.className().stringValue();
                            targets.add(descriptor.substring(1, descriptor.length() - 1));
                        } else if (value instanceof AnnotationValue.OfString name) {
                            targets.add(name.stringValue().replace('.', '/'));
                        }
                    }
                }
            }
        });
        return targets;
    }

    private static List<Annotation> annotations(List<? extends Attribute<?>> attributes) {
        List<Annotation> result = new ArrayList<>();
        for (Attribute<?> attribute : attributes) {
            if (attribute instanceof RuntimeVisibleAnnotationsAttribute visible) {
                result.addAll(visible.annotations());
            } else if (attribute instanceof RuntimeInvisibleAnnotationsAttribute invisible) {
                result.addAll(invisible.annotations());
            }
        }
        return result;
    }

    static Optional<Annotation> annotation(List<? extends Attribute<?>> attributes, String type) {
        return annotations(attributes).stream()
                .filter(annotation -> annotation.className().equalsString(type))
                .findFirst();
    }

    static boolean has(List<? extends Attribute<?>> attributes, String type) {
        return annotation(attributes, type).isPresent();
    }

    /** The annotation's {@code value} text, when it has a non-empty one. */
    static Optional<String> value(Annotation annotation) {
        for (AnnotationElement element : annotation.elements()) {
            if (element.name().equalsString("value")
                    && element.value() instanceof AnnotationValue.OfString text
                    && !text.stringValue().isEmpty()) {
                return Optional.of(text.stringValue());
            }
        }
        return Optional.empty();
    }

    private static void strings(AnnotationValue value, List<String> out) {
        if (value instanceof AnnotationValue.OfString text) {
            out.add(text.stringValue());
        } else if (value instanceof AnnotationValue.OfArray array) {
            array.values().forEach(item -> strings(item, out));
        }
    }

    /** {@code [value, target]} of each {@code @At}. */
    private static void points(AnnotationValue value, List<String[]> out) {
        if (value instanceof AnnotationValue.OfArray array) {
            array.values().forEach(item -> points(item, out));
        } else if (value instanceof AnnotationValue.OfAnnotation at) {
            String kind = null;
            String target = null;
            for (AnnotationElement element : at.annotation().elements()) {
                if (element.value() instanceof AnnotationValue.OfString text) {
                    if (element.name().equalsString("value")) {
                        kind = text.stringValue();
                    } else if (element.name().equalsString("target")) {
                        target = text.stringValue();
                    }
                }
            }
            out.add(new String[] {kind, target});
        }
    }

    /**
     * Whether {@code method} has the instruction Mixin's target notation names: {@code Lowner;name(descriptor)} for a
     * call, {@code Lowner;name:descriptor} for a field, {@code Lowner;}, {@code owner} or {@code (arguments)Lowner;}
     * for {@code NEW}.
     */
    static boolean contains(MethodModel method, String target) {
        if (method.code().isEmpty()) {
            return false;
        }
        String owner;
        String rest;
        if (target.startsWith("(") && target.endsWith(";")) {
            owner = target.substring(target.lastIndexOf(')') + 2, target.length() - 1);
            rest = "";
        } else if (target.startsWith("L") && target.indexOf(';') > 0) {
            owner = target.substring(1, target.indexOf(';'));
            rest = target.substring(target.indexOf(';') + 1);
        } else {
            owner = target;
            rest = "";
        }
        int split = rest.indexOf('(') >= 0 ? rest.indexOf('(') : rest.indexOf(':');
        String name = split < 0 ? rest : rest.substring(0, split);
        String descriptor = split < 0 ? "" : rest.substring(split).replaceFirst("^:", "");
        for (var element : method.code().get().elementList()) {
            if (element instanceof InvokeInstruction call) {
                if (call.owner().asInternalName().equals(owner)
                        && call.name().equalsString(name)
                        && (descriptor.isEmpty()
                                || call.typeSymbol().descriptorString().equals(descriptor))) {
                    return true;
                }
            } else if (element instanceof FieldInstruction field) {
                if (field.owner().asInternalName().equals(owner)
                        && field.name().equalsString(name)
                        && (descriptor.isEmpty() || field.type().equalsString(descriptor))) {
                    return true;
                }
            } else if (element instanceof NewObjectInstruction created) {
                if (name.isEmpty() && created.className().asInternalName().equals(owner)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The vanilla and the patched game's classes, parsed once each. */
    static final class Classes {

        private final Function<String, Optional<byte[]>> vanillaBytes;
        private final GameClassBytes patchedBytes;
        private final Map<String, Optional<ClassModel>> vanilla = new HashMap<>();
        private final Map<String, Optional<ClassModel>> patched = new HashMap<>();

        Classes(Function<String, Optional<byte[]>> vanillaBytes, GameClassBytes patchedBytes) {
            this.vanillaBytes = vanillaBytes;
            this.patchedBytes = patchedBytes;
        }

        Optional<ClassModel> vanilla(String name) {
            return vanilla.computeIfAbsent(
                    name,
                    key -> vanillaBytes.apply(key).map(bytes -> ClassFile.of().parse(bytes)));
        }

        Optional<ClassModel> patched(String name) {
            return patched.computeIfAbsent(
                    name,
                    key -> patchedBytes
                            .classBytes(key)
                            .map(bytes -> ClassFile.of().parse(bytes)));
        }
    }
}
