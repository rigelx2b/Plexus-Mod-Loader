package dev.polymodloader.compat.fabric.mixin;

import static java.lang.constant.ConstantDescs.CD_String;
import static java.lang.constant.ConstantDescs.CD_boolean;
import static java.lang.constant.ConstantDescs.CD_float;
import static java.lang.constant.ConstantDescs.CD_int;
import static java.lang.constant.ConstantDescs.CD_void;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.polymodloader.api.runtime.GameSide;
import dev.polymodloader.compat.bridge.GameClassBytes;
import dev.polymodloader.compat.bridge.HostedLaunch;
import dev.polymodloader.compat.bridge.InjectionPointReplacement;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Fabric mixins against a host's patched classes: moved, optional and left-out mixins (ADR-0021 G8). */
class HostPatchAdjustmentsTest {

    private static final ClassDesc TARGET = ClassDesc.of("t.Target");
    private static final String CONFIG = "example.mixins.json";
    private static final String CONFIG_TEXT = "{\"package\":\"m\",\"mixins\":[\"InjectMixin\",\"AccessorMixin\"]}";

    @TempDir
    Path directory;

    @Test
    void injectionsAreMovedOrMadeOptionalAndMixinsUsingRemovedMembersAreLeftOut() throws Exception {
        // Vanilla calls old() and moved() and has the field gone; the host's patch calls replacement() instead of
        // moved(), drops old() and the field.
        byte[] vanilla = target(true);
        byte[] patched = target(false);
        Path jar = jar(Map.of(
                CONFIG, CONFIG_TEXT, "m/InjectMixin.class", injectMixin(), "m/AccessorMixin.class", accessorMixin()));
        HostedLaunch host = new HostedLaunch(
                "Host 1",
                List.of(),
                List.of(new InjectionPointReplacement(
                        "t/Target", "run", "Lt/Target;moved()V", "Lt/Target;replacement()V")),
                directory);

        HostPatchAdjustments adjustments = HostPatchAdjustments.plan(
                host,
                GameSide.DEDICATED_SERVER,
                Map.of(CONFIG, "example"),
                Map.of("example", jar),
                name -> name.equals("t/Target") ? Optional.of(vanilla) : Optional.empty(),
                classes(patched));

        assertEquals(3, adjustments.findings().size(), adjustments.findings().toString());
        assertTrue(adjustments.findings().stream()
                .anyMatch(finding -> finding.leftOut() && finding.mixin().equals("m/AccessorMixin")));
        String config = new String(
                adjustments
                        .config(CONFIG, CONFIG_TEXT.getBytes(StandardCharsets.UTF_8))
                        .orElseThrow(),
                StandardCharsets.UTF_8);
        assertTrue(config.contains("InjectMixin") && !config.contains("AccessorMixin"), config);

        ClassModel applied = ClassFile.of().parse(adjustments.apply("m.InjectMixin", injectMixin()));
        String annotations = applied.methods().stream()
                .flatMap(method ->
                        method.findAttribute(java.lang.classfile.Attributes.runtimeVisibleAnnotations()).stream())
                .flatMap(attribute -> attribute.annotations().stream())
                .map(Annotation::toString)
                .toList()
                .toString();
        assertTrue(annotations.contains("require"), annotations);
        assertTrue(annotations.contains("Lt/Target;replacement()V"), annotations);
        assertFalse(annotations.contains("Lt/Target;moved()V"), annotations);
    }

    /**
     * The host's patch adds a parameter to the method an {@code @Inject} handler was written for (Forge adds a {@code
     * Frustum} to {@code LevelExtractor.extractVisibleBlockEntities}; Sodium injects there). Mixin would reject the
     * handler's descriptor and, with it, every other mixin on that class. The handler stays as a plain method and a
     * bridge with the patched parameters carries the injection, so it still runs.
     */
    @Test
    void anInjectionIntoAMethodThePatchGaveMoreParametersGetsABridge() throws Exception {
        byte[] vanilla = extractTarget(MethodTypeDesc.of(CD_void, CD_String, CD_float));
        byte[] patched = extractTarget(MethodTypeDesc.of(CD_void, CD_String, CD_float, CD_int));
        MethodTypeDesc handlerType = MethodTypeDesc.of(CD_void, CD_String, CD_float, CALLBACK_INFO);
        Path jar = jar(Map.of(EXTRACT_CONFIG, EXTRACT_CONFIG_TEXT, "m/ExtractMixin.class", extractMixin(handlerType)));

        HostPatchAdjustments adjustments = HostPatchAdjustments.plan(
                new HostedLaunch("Host 1", List.of(), List.of(), directory),
                GameSide.CLIENT,
                Map.of(EXTRACT_CONFIG, "example"),
                Map.of("example", jar),
                name -> name.equals("t/Target") ? Optional.of(vanilla) : Optional.empty(),
                classes(patched));

        assertEquals(1, adjustments.findings().size(), adjustments.findings().toString());
        assertFalse(adjustments.findings().getFirst().leftOut());
        assertTrue(
                adjustments.findings().getFirst().reason().contains("runs with the patched parameters"),
                adjustments.findings().toString());
        ClassModel applied = ClassFile.of().parse(adjustments.apply("m.ExtractMixin", extractMixin(handlerType)));
        MethodTypeDesc bridgeType = MethodTypeDesc.of(CD_void, CD_String, CD_float, CD_int, CALLBACK_INFO);
        MethodModel original = method(applied, "onExtract", handlerType);
        MethodModel bridge = applied.methods().stream()
                .filter(method -> method.methodType().equalsString(bridgeType.descriptorString()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no bridge with " + bridgeType.descriptorString()));
        assertFalse(annotationsOf(original).contains("Inject"), annotationsOf(original));
        assertTrue(
                annotationsOf(bridge).contains("Inject")
                        && annotationsOf(bridge).contains("require"),
                annotationsOf(bridge));
        String calls = bridge.code().orElseThrow().elementList().stream()
                .filter(element -> element instanceof InvokeInstruction)
                .map(Object::toString)
                .toList()
                .toString();
        assertTrue(calls.contains("onExtract") && calls.contains(handlerType.descriptorString()), calls);
    }

    /** A parameter the patch changed rather than added: the injection cannot run, so only it is taken out. */
    @Test
    void anInjectionWhoseParametersThePatchChangedIsTakenOut() throws Exception {
        byte[] vanilla = extractTarget(MethodTypeDesc.of(CD_void, CD_String, CD_float));
        byte[] patched = extractTarget(MethodTypeDesc.of(CD_void, CD_String, CD_int));
        MethodTypeDesc handlerType = MethodTypeDesc.of(CD_void, CD_String, CD_float, CALLBACK_INFO);
        Path jar = jar(Map.of(EXTRACT_CONFIG, EXTRACT_CONFIG_TEXT, "m/ExtractMixin.class", extractMixin(handlerType)));

        HostPatchAdjustments adjustments = HostPatchAdjustments.plan(
                new HostedLaunch("Host 1", List.of(), List.of(), directory),
                GameSide.CLIENT,
                Map.of(EXTRACT_CONFIG, "example"),
                Map.of("example", jar),
                name -> name.equals("t/Target") ? Optional.of(vanilla) : Optional.empty(),
                classes(patched));

        assertEquals(1, adjustments.findings().size(), adjustments.findings().toString());
        assertTrue(
                adjustments.findings().getFirst().reason().contains("does not run"),
                adjustments.findings().toString());
        ClassModel applied = ClassFile.of().parse(adjustments.apply("m.ExtractMixin", extractMixin(handlerType)));
        assertEquals(1, applied.methods().size());
        assertFalse(annotationsOf(method(applied, "onExtract", handlerType)).contains("Inject"));
    }

    /**
     * The patch reordered a lambda's parameters and added one (Forge's {@code
     * SimpleJsonResourceReloadListener.lambda$scanDirectory$0}: {@code (Map, Identifier, Object)} becomes {@code (Codec,
     * Identifier, Map, Object)}; Fabric API's resource conditions skip data there). Each handler parameter's type is in
     * the patched parameters exactly once, so the bridge passes each on from where it now is.
     */
    @Test
    void anInjectionIntoAMethodWhoseParametersThePatchReorderedGetsABridge() throws Exception {
        byte[] vanilla = extractTarget(MethodTypeDesc.of(CD_void, CD_String, CD_float));
        byte[] patched = extractTarget(MethodTypeDesc.of(CD_void, CD_int, CD_float, CD_String));
        MethodTypeDesc handlerType = MethodTypeDesc.of(CD_void, CD_String, CD_float, CALLBACK_INFO);
        Path jar = jar(Map.of(EXTRACT_CONFIG, EXTRACT_CONFIG_TEXT, "m/ExtractMixin.class", extractMixin(handlerType)));

        HostPatchAdjustments adjustments = HostPatchAdjustments.plan(
                new HostedLaunch("Host 1", List.of(), List.of(), directory),
                GameSide.CLIENT,
                Map.of(EXTRACT_CONFIG, "example"),
                Map.of("example", jar),
                name -> name.equals("t/Target") ? Optional.of(vanilla) : Optional.empty(),
                classes(patched));

        assertEquals(1, adjustments.findings().size(), adjustments.findings().toString());
        assertTrue(
                adjustments.findings().getFirst().reason().contains("runs with the patched parameters"),
                adjustments.findings().toString());
        ClassModel applied = ClassFile.of().parse(adjustments.apply("m.ExtractMixin", extractMixin(handlerType)));
        MethodModel bridge = method(
                applied,
                "poly$hostParameters$onExtract",
                MethodTypeDesc.of(CD_void, CD_int, CD_float, CD_String, CALLBACK_INFO));
        // this, then the String (slot 3) and the float (slot 2) where the patch put them, then the CallbackInfo.
        assertEquals(List.of(0, 3, 2, 4), loadedSlots(bridge));
    }

    /** A handler parameter whose type the patched method has twice cannot be placed: that injection is taken out. */
    @Test
    void anInjectionWhoseReorderedParametersAreAmbiguousIsTakenOut() throws Exception {
        byte[] vanilla = extractTarget(MethodTypeDesc.of(CD_void, CD_String, CD_float));
        byte[] patched = extractTarget(MethodTypeDesc.of(CD_void, CD_float, CD_String, CD_String));
        MethodTypeDesc handlerType = MethodTypeDesc.of(CD_void, CD_String, CD_float, CALLBACK_INFO);
        Path jar = jar(Map.of(EXTRACT_CONFIG, EXTRACT_CONFIG_TEXT, "m/ExtractMixin.class", extractMixin(handlerType)));

        HostPatchAdjustments adjustments = HostPatchAdjustments.plan(
                new HostedLaunch("Host 1", List.of(), List.of(), directory),
                GameSide.CLIENT,
                Map.of(EXTRACT_CONFIG, "example"),
                Map.of("example", jar),
                name -> name.equals("t/Target") ? Optional.of(vanilla) : Optional.empty(),
                classes(patched));

        assertTrue(
                adjustments.findings().getFirst().reason().contains("does not run"),
                adjustments.findings().toString());
    }

    /**
     * The host's replacement call has another shape than the call it replaced: an {@code @Inject} moves there (it only
     * needs the place), a {@code @Redirect} written for the old call's arguments and result does not.
     */
    @Test
    void onlyAnInjectMovesToAReplacementOfAnotherShape() throws Exception {
        byte[] vanilla = target(true);
        byte[] patched = target(false);
        byte[] mixin = mixin(
                "m.InjectMixin",
                List.of(inject("first", "Lt/Target;moved()V"), new Handler("second", redirect("Lt/Target;moved()V"))));
        Path jar =
                jar(Map.of(CONFIG, "{\"package\":\"m\",\"mixins\":[\"InjectMixin\"]}", "m/InjectMixin.class", mixin));
        HostedLaunch host = new HostedLaunch(
                "Host 1",
                List.of(),
                List.of(new InjectionPointReplacement(
                        "t/Target", "run", "Lt/Target;moved()V", "Lt/Target;replacement(I)V")),
                directory);

        HostPatchAdjustments adjustments = HostPatchAdjustments.plan(
                host,
                GameSide.DEDICATED_SERVER,
                Map.of(CONFIG, "example"),
                Map.of("example", jar),
                name -> name.equals("t/Target") ? Optional.of(vanilla) : Optional.empty(),
                classes(patchedWithReplacementTakingAnInt()));

        String findings = adjustments.findings().toString();
        assertTrue(findings.contains("@Inject first") && findings.contains("now applies"), findings);
        assertTrue(findings.contains("@Redirect second") && findings.contains("does not run"), findings);
    }

    /**
     * The host's patch moved the call an {@code @Inject} runs before into a helper of the same class that makes it
     * exactly when it returns true (Forge's {@code ServerPlayerGameMode.removeBlock}, which now calls {@code
     * Block.destroy}; Fabric API's {@code PlayerBlockBreakEvents.AFTER} runs before that call). The handler stays a plain
     * method; a MixinExtras {@code @WrapOperation} bridge on each helper call runs it after a true result, with the
     * target method's parameters and the handler's own {@code @Local} values.
     */
    @Test
    void anInjectionBeforeACallMovedIntoAHelperRunsAfterTheHelperReturnsTrue() throws Exception {
        MethodTypeDesc handlerType = MethodTypeDesc.of(CD_void, CD_String, CALLBACK_INFO_RETURNABLE, CD_int);
        byte[] mixin = helperMixin(handlerType, false);
        Path jar =
                jar(Map.of(CONFIG, "{\"package\":\"m\",\"mixins\":[\"HelperMixin\"]}", "m/HelperMixin.class", mixin));

        HostPatchAdjustments adjustments = HostPatchAdjustments.plan(
                helperHost(),
                GameSide.DEDICATED_SERVER,
                Map.of(CONFIG, "example"),
                Map.of("example", jar),
                name -> name.equals("t/Target") ? Optional.of(helperTarget(true)) : Optional.empty(),
                classes(helperTarget(false)));

        assertEquals(1, adjustments.findings().size(), adjustments.findings().toString());
        assertTrue(
                adjustments.findings().getFirst().reason().contains("runs after each call of")
                        && adjustments.findings().getFirst().reason().contains("Lt/Target;helper(Ljava/lang/String;)Z"),
                adjustments.findings().toString());
        byte[] applied = adjustments.apply("m.HelperMixin", mixin);
        assertEquals(List.of(), ClassFile.of().verify(applied), "the changed mixin class verifies");
        ClassModel model = ClassFile.of().parse(applied);
        assertFalse(annotationsOf(method(model, "onMoved", handlerType)).contains("Inject"));
        MethodModel bridge = method(
                model,
                "poly$hostCall$onMoved",
                MethodTypeDesc.of(CD_boolean, TARGET, CD_String, OPERATION, CD_String, CD_int));
        String annotations = annotationsOf(bridge);
        assertTrue(
                annotations.contains("WrapOperation")
                        && annotations.contains("run(Ljava/lang/String;)Z")
                        && annotations.contains("Lt/Target;helper(Ljava/lang/String;)Z")
                        && annotations.contains("require"),
                annotations);
        String parameterAnnotations = bridge.findAttribute(
                        java.lang.classfile.Attributes.runtimeInvisibleParameterAnnotations())
                .map(attribute -> attribute.parameterAnnotations().toString())
                .orElse("[]");
        assertTrue(parameterAnnotations.contains("Local"), parameterAnnotations);
        String calls = bridge.code().orElseThrow().elementList().stream()
                .filter(element -> element instanceof InvokeInstruction)
                .map(Object::toString)
                .toList()
                .toString();
        assertTrue(
                calls.contains("Operation") && calls.contains("onMoved") && calls.contains("CallbackInfoReturnable"),
                calls);
    }

    /** A cancellable injection cannot run after the helper: cancelling there would not skip the moved call. */
    @Test
    void aCancellableInjectionBeforeACallMovedIntoAHelperDoesNotRun() throws Exception {
        MethodTypeDesc handlerType = MethodTypeDesc.of(CD_void, CD_String, CALLBACK_INFO_RETURNABLE, CD_int);
        byte[] mixin = helperMixin(handlerType, true);
        Path jar =
                jar(Map.of(CONFIG, "{\"package\":\"m\",\"mixins\":[\"HelperMixin\"]}", "m/HelperMixin.class", mixin));

        HostPatchAdjustments adjustments = HostPatchAdjustments.plan(
                helperHost(),
                GameSide.DEDICATED_SERVER,
                Map.of(CONFIG, "example"),
                Map.of("example", jar),
                name -> name.equals("t/Target") ? Optional.of(helperTarget(true)) : Optional.empty(),
                classes(helperTarget(false)));

        assertTrue(
                adjustments.findings().getFirst().reason().contains("does not run"),
                adjustments.findings().toString());
        ClassModel model = ClassFile.of().parse(adjustments.apply("m.HelperMixin", mixin));
        assertEquals(1, model.methods().size());
    }

    /**
     * A mixin adds an interface whose default method the host's patch already gives the class through its own interface
     * (Fabric API's {@code FabricItemStack.getCraftingRemainder()} and Forge's {@code
     * IForgeItemStack.getCraftingRemainder()} on {@code ItemStack}). The JVM rejects every call of such a method
     * ("Conflicting default methods"), so crafting would fail. The class keeps the host's default: the mixin gets a
     * method that calls it, and overrides in subclasses still win.
     */
    @Test
    void aDefaultMethodBothTheHostsAndAModsInterfaceGiveTheClassCallsTheHostOne() throws Exception {
        MethodTypeDesc remainder = MethodTypeDesc.of(CD_String);
        byte[] hostApi = defaultInterface("h.HostApi", "remainder", remainder);
        byte[] modApi = defaultInterface("m.ModApi", "remainder", remainder);
        byte[] patched =
                ClassFile.of().build(TARGET, builder -> builder.withInterfaceSymbols(ClassDesc.of("h.HostApi")));
        byte[] vanilla = ClassFile.of().build(TARGET, builder -> {});
        byte[] mixin = ClassFile.of().build(ClassDesc.of("m.StackMixin"), builder -> {
            builder.with(RuntimeInvisibleAnnotationsAttribute.of(mixinAnnotation()));
            builder.withInterfaceSymbols(ClassDesc.of("m.ModApi"));
        });
        Path jar = jar(Map.of(
                CONFIG,
                "{\"package\":\"m\",\"mixins\":[\"StackMixin\"]}",
                "m/StackMixin.class",
                mixin,
                "m/ModApi.class",
                modApi));

        HostPatchAdjustments adjustments = HostPatchAdjustments.plan(
                new HostedLaunch("Host 1", List.of(), List.of(), directory),
                GameSide.DEDICATED_SERVER,
                Map.of(CONFIG, "example"),
                Map.of("example", jar),
                name -> name.equals("t/Target") ? Optional.of(vanilla) : Optional.empty(),
                classes(Map.of("t/Target", patched, "h/HostApi", hostApi)));

        assertEquals(1, adjustments.findings().size(), adjustments.findings().toString());
        String reason = adjustments.findings().getFirst().reason();
        assertTrue(reason.contains("remainder()Ljava/lang/String;") && reason.contains("h/HostApi"), reason);
        byte[] applied = adjustments.apply("m.StackMixin", mixin);
        MethodModel added = method(ClassFile.of().parse(applied), "remainder", remainder);
        assertTrue((added.flags().flagsMask() & ClassFile.ACC_PUBLIC) != 0);
        String calls = added.code().orElseThrow().elementList().stream()
                .filter(element -> element instanceof InvokeInstruction)
                .map(Object::toString)
                .toList()
                .toString();
        assertTrue(calls.contains("INVOKESPECIAL") && calls.contains("h/HostApi.remainder"), calls);
    }

    /** No conflict when the class itself has the method: nothing is added. */
    @Test
    void aDefaultMethodTheClassDeclaresIsNoConflict() throws Exception {
        MethodTypeDesc remainder = MethodTypeDesc.of(CD_String);
        byte[] hostApi = defaultInterface("h.HostApi", "remainder", remainder);
        byte[] modApi = defaultInterface("m.ModApi", "remainder", remainder);
        byte[] patched = ClassFile.of().build(TARGET, builder -> {
            builder.withInterfaceSymbols(ClassDesc.of("h.HostApi"));
            builder.withMethodBody("remainder", remainder, ClassFile.ACC_PUBLIC, code -> {
                code.aconst_null();
                code.areturn();
            });
        });
        byte[] mixin = ClassFile.of().build(ClassDesc.of("m.StackMixin"), builder -> {
            builder.with(RuntimeInvisibleAnnotationsAttribute.of(mixinAnnotation()));
            builder.withInterfaceSymbols(ClassDesc.of("m.ModApi"));
        });
        Path jar = jar(Map.of(
                CONFIG,
                "{\"package\":\"m\",\"mixins\":[\"StackMixin\"]}",
                "m/StackMixin.class",
                mixin,
                "m/ModApi.class",
                modApi));

        HostPatchAdjustments adjustments = HostPatchAdjustments.plan(
                new HostedLaunch("Host 1", List.of(), List.of(), directory),
                GameSide.DEDICATED_SERVER,
                Map.of(CONFIG, "example"),
                Map.of("example", jar),
                name -> name.equals("t/Target")
                        ? Optional.of(ClassFile.of().build(TARGET, builder -> {}))
                        : Optional.empty(),
                classes(Map.of("t/Target", patched, "h/HostApi", hostApi)));

        assertEquals(List.of(), adjustments.findings());
    }

    private static byte[] defaultInterface(String name, String method, MethodTypeDesc type) {
        return ClassFile.of().build(ClassDesc.of(name), builder -> {
            builder.withFlags(ClassFile.ACC_PUBLIC | ClassFile.ACC_INTERFACE | ClassFile.ACC_ABSTRACT);
            builder.withMethodBody(method, type, ClassFile.ACC_PUBLIC, code -> {
                code.ldc(name);
                code.areturn();
            });
        });
    }

    private static GameClassBytes classes(Map<String, byte[]> patched) {
        return new GameClassBytes() {
            @Override
            public Optional<byte[]> classBytes(String className) {
                return Optional.ofNullable(patched.get(className.replace('.', '/')));
            }

            @Override
            public boolean isDefined(String className) {
                return false;
            }
        };
    }

    private static final ClassDesc CALLBACK_INFO_RETURNABLE =
            ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;");
    private static final ClassDesc OPERATION =
            ClassDesc.ofDescriptor("Lcom/llamalad7/mixinextras/injector/wrapoperation/Operation;");

    private HostedLaunch helperHost() {
        return new HostedLaunch(
                "Host 1",
                List.of(),
                List.of(new InjectionPointReplacement(
                        "t/Target",
                        "run",
                        "Lt/Target;moved()V",
                        "Lt/Target;helper(Ljava/lang/String;)Z",
                        InjectionPointReplacement.Placement.AFTER_TRUE_RESULT)),
                directory);
    }

    /**
     * {@code boolean run(String)}: vanilla calls {@code moved()} itself; patched calls {@code helper(String)}, which calls
     * {@code moved()} and returns true.
     */
    private static byte[] helperTarget(boolean vanilla) {
        MethodTypeDesc run = MethodTypeDesc.of(CD_boolean, CD_String);
        MethodTypeDesc helper = MethodTypeDesc.of(CD_boolean, CD_String);
        return ClassFile.of().build(TARGET, builder -> {
            builder.withMethodBody("run", run, ClassFile.ACC_PUBLIC, code -> {
                if (vanilla) {
                    code.invokestatic(TARGET, "moved", MethodTypeDesc.of(CD_void));
                } else {
                    code.aload(0);
                    code.aload(1);
                    code.invokevirtual(TARGET, "helper", helper);
                    code.pop();
                }
                code.iconst_1();
                code.ireturn();
            });
            if (!vanilla) {
                builder.withMethodBody("helper", helper, ClassFile.ACC_PRIVATE, code -> {
                    code.invokestatic(TARGET, "moved", MethodTypeDesc.of(CD_void));
                    code.iconst_1();
                    code.ireturn();
                });
            }
        });
    }

    /**
     * {@code @Inject(method = "run", at = @At(value = "INVOKE", target = "Lt/Target;moved()V"))} on {@code onMoved(String,
     * CallbackInfoReturnable, @Local(name = "count") int)}.
     */
    private static byte[] helperMixin(MethodTypeDesc handlerType, boolean cancellable) {
        List<AnnotationElement> elements = new java.util.ArrayList<>(List.of(
                AnnotationElement.of("method", AnnotationValue.ofArray(AnnotationValue.ofString("run"))),
                AnnotationElement.of(
                        "at",
                        AnnotationValue.ofArray(AnnotationValue.ofAnnotation(Annotation.of(
                                ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/At;"),
                                AnnotationElement.ofString("value", "INVOKE"),
                                AnnotationElement.ofString("target", "Lt/Target;moved()V")))))));
        if (cancellable) {
            elements.add(AnnotationElement.ofBoolean("cancellable", true));
        }
        Annotation inject =
                Annotation.of(ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/Inject;"), elements);
        Annotation local = Annotation.of(
                ClassDesc.ofDescriptor("Lcom/llamalad7/mixinextras/sugar/Local;"),
                AnnotationElement.of("name", AnnotationValue.ofArray(AnnotationValue.ofString("count"))));
        return ClassFile.of().build(ClassDesc.of("m.HelperMixin"), builder -> {
            builder.with(RuntimeInvisibleAnnotationsAttribute.of(mixinAnnotation()));
            builder.withMethod("onMoved", handlerType, ClassFile.ACC_PRIVATE, method -> {
                method.with(RuntimeVisibleAnnotationsAttribute.of(inject));
                method.with(java.lang.classfile.attribute.RuntimeInvisibleParameterAnnotationsAttribute.of(
                        List.of(List.of(), List.of(), List.of(local))));
                method.withCode(code -> code.return_());
            });
        });
    }

    private static byte[] patchedWithReplacementTakingAnInt() {
        return ClassFile.of().build(TARGET, builder -> {
            builder.withMethodBody("run", MethodTypeDesc.of(CD_void), 0, code -> {
                code.iconst_1();
                code.invokestatic(TARGET, "replacement", MethodTypeDesc.of(CD_void, CD_int));
                code.return_();
            });
        });
    }

    private static Annotation redirect(String target) {
        return Annotation.of(
                ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/Redirect;"),
                AnnotationElement.of("method", AnnotationValue.ofArray(AnnotationValue.ofString("run"))),
                AnnotationElement.of(
                        "at",
                        AnnotationValue.ofAnnotation(Annotation.of(
                                ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/At;"),
                                AnnotationElement.ofString("value", "INVOKE"),
                                AnnotationElement.ofString("target", target)))));
    }

    private static List<Integer> loadedSlots(MethodModel method) {
        return method.code().orElseThrow().elementList().stream()
                .filter(element -> element instanceof java.lang.classfile.instruction.LoadInstruction)
                .map(element -> ((java.lang.classfile.instruction.LoadInstruction) element).slot())
                .toList();
    }

    @Test
    void withoutAHostNothingChanges() {
        HostPatchAdjustments adjustments = HostPatchAdjustments.plan(
                HostedLaunch.NONE,
                GameSide.DEDICATED_SERVER,
                Map.of(CONFIG, "example"),
                Map.of(),
                name -> Optional.empty(),
                classes(new byte[0]));

        byte[] mixin = injectMixin();
        assertEquals(HostPatchAdjustments.NONE, adjustments);
        assertEquals(mixin, adjustments.apply("m.InjectMixin", mixin));
    }

    private static final String EXTRACT_CONFIG = "extract.mixins.json";
    private static final String EXTRACT_CONFIG_TEXT = "{\"package\":\"m\",\"client\":[\"ExtractMixin\"]}";
    private static final ClassDesc CALLBACK_INFO =
            ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;");

    private static byte[] extractTarget(MethodTypeDesc type) {
        return ClassFile.of()
                .build(
                        TARGET,
                        builder ->
                                builder.withMethodBody("extract", type, ClassFile.ACC_PUBLIC, code -> code.return_()));
    }

    /** {@code @Inject(method = "extract", at = @At("HEAD"))} on an instance handler that reads its parameters. */
    private static byte[] extractMixin(MethodTypeDesc handlerType) {
        Annotation inject = Annotation.of(
                ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/Inject;"),
                AnnotationElement.of("method", AnnotationValue.ofArray(AnnotationValue.ofString("extract"))),
                AnnotationElement.of(
                        "at",
                        AnnotationValue.ofArray(AnnotationValue.ofAnnotation(Annotation.of(
                                ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/At;"),
                                AnnotationElement.ofString("value", "HEAD"))))));
        return ClassFile.of().build(ClassDesc.of("m.ExtractMixin"), builder -> {
            builder.with(RuntimeInvisibleAnnotationsAttribute.of(mixinAnnotation()));
            builder.withMethod("onExtract", handlerType, ClassFile.ACC_PRIVATE, method -> {
                method.with(RuntimeVisibleAnnotationsAttribute.of(inject));
                method.withCode(code -> {
                    code.aload(1);
                    code.pop();
                    code.fload(2);
                    code.pop();
                    code.return_();
                });
            });
        });
    }

    private static MethodModel method(ClassModel model, String name, MethodTypeDesc type) {
        return model.methods().stream()
                .filter(method -> method.methodName().equalsString(name)
                        && method.methodType().equalsString(type.descriptorString()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no method " + name + type.descriptorString()));
    }

    private static String annotationsOf(MethodModel method) {
        return method.findAttribute(java.lang.classfile.Attributes.runtimeVisibleAnnotations())
                .map(attribute -> attribute.annotations().toString())
                .orElse("[]");
    }

    private static byte[] target(boolean vanilla) {
        return ClassFile.of().build(TARGET, builder -> {
            if (vanilla) {
                builder.withField("gone", CD_int, 0);
            }
            builder.withMethodBody("run", MethodTypeDesc.of(CD_void), 0, code -> {
                if (vanilla) {
                    code.invokestatic(TARGET, "old", MethodTypeDesc.of(CD_void));
                    code.invokestatic(TARGET, "moved", MethodTypeDesc.of(CD_void));
                } else {
                    code.invokestatic(TARGET, "replacement", MethodTypeDesc.of(CD_void));
                }
                code.return_();
            });
        });
    }

    private static byte[] injectMixin() {
        return mixin(
                "m.InjectMixin", List.of(inject("first", "Lt/Target;old()V"), inject("second", "Lt/Target;moved()V")));
    }

    private static byte[] accessorMixin() {
        return ClassFile.of().build(ClassDesc.of("m.AccessorMixin"), builder -> {
            builder.with(RuntimeInvisibleAnnotationsAttribute.of(mixinAnnotation()));
            builder.withMethod(
                    "getGone",
                    MethodTypeDesc.of(CD_int),
                    ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT,
                    method -> method.with(RuntimeVisibleAnnotationsAttribute.of(Annotation.of(
                            ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/gen/Accessor;"),
                            AnnotationElement.ofString("value", "gone")))));
        });
    }

    private record Handler(String name, Annotation annotation) {}

    private static Handler inject(String name, String target) {
        return new Handler(
                name,
                Annotation.of(
                        ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/Inject;"),
                        AnnotationElement.of("method", AnnotationValue.ofArray(AnnotationValue.ofString("run"))),
                        AnnotationElement.of(
                                "at",
                                AnnotationValue.ofArray(AnnotationValue.ofAnnotation(Annotation.of(
                                        ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/At;"),
                                        AnnotationElement.ofString("value", "INVOKE"),
                                        AnnotationElement.ofString("target", target)))))));
    }

    private static byte[] mixin(String name, List<Handler> handlers) {
        return ClassFile.of().build(ClassDesc.of(name), builder -> {
            builder.with(RuntimeInvisibleAnnotationsAttribute.of(mixinAnnotation()));
            for (Handler handler : handlers) {
                builder.withMethod(handler.name(), MethodTypeDesc.of(CD_void), ClassFile.ACC_PRIVATE, method -> {
                    method.with(RuntimeVisibleAnnotationsAttribute.of(handler.annotation()));
                    method.withCode(code -> code.return_());
                });
            }
        });
    }

    private static Annotation mixinAnnotation() {
        return Annotation.of(
                ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/Mixin;"),
                AnnotationElement.of("value", AnnotationValue.ofArray(AnnotationValue.ofClass(TARGET))));
    }

    private static GameClassBytes classes(byte[] patched) {
        return new GameClassBytes() {
            @Override
            public Optional<byte[]> classBytes(String className) {
                return className.replace('.', '/').equals("t/Target") ? Optional.of(patched) : Optional.empty();
            }

            @Override
            public boolean isDefined(String className) {
                return false;
            }
        };
    }

    private Path jar(Map<String, Object> entries) throws IOException {
        Path jar = directory.resolve("mod.jar");
        try (OutputStream file = Files.newOutputStream(jar);
                JarOutputStream out = new JarOutputStream(file)) {
            for (Map.Entry<String, Object> entry : entries.entrySet()) {
                out.putNextEntry(new JarEntry(entry.getKey()));
                out.write(
                        entry.getValue() instanceof byte[] bytes
                                ? bytes
                                : entry.getValue().toString().getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
        return jar;
    }
}
