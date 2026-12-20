package dev.plexusmodloader.compat.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.MethodModel;
import java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeInvisibleParameterAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * {@link ForeignMixinRetarget.Kind#LONGER_BODY} (ADR-0051 99), on the shape of supermartijn642corelib's {@code
 * ModelManagerMixin}: an {@code @Inject} into the static {@code discoverModelDependencies} before {@code
 * ModelDiscovery.missingModel()}, with the method's arguments, the callback and a MixinExtras {@code @Local}. NeoForge's
 * game calls a form with one more argument, which holds the body; the shorter form only calls it.
 */
class ForeignMixinLongerBodiesTest {

    private static final String MODELS = "net/minecraft/client/resources/model/ModelManager";
    private static final ClassDesc MODELS_DESC = ClassDesc.ofInternalName(MODELS);
    private static final ClassDesc DISCOVERY = ClassDesc.of("example.ModelDiscovery");
    private static final ClassDesc STANDALONE = ClassDesc.of("example.StandaloneModels");
    private static final ClassDesc CALLBACK =
            ClassDesc.ofInternalName("org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable");
    private static final MethodTypeDesc SHORTER =
            MethodTypeDesc.of(ConstantDescs.CD_Object, ConstantDescs.CD_Map, ConstantDescs.CD_String);
    private static final MethodTypeDesc LONGER = SHORTER.insertParameterTypes(2, STANDALONE);
    private static final MethodTypeDesc MISSING = MethodTypeDesc.of(ConstantDescs.CD_Object);
    private static final String SHORTER_NAME = "discoverModelDependencies" + SHORTER.descriptorString();
    private static final String LONGER_NAME = "discoverModelDependencies" + LONGER.descriptorString();
    private static final String MISSING_CALL = "Lexample/ModelDiscovery;missingModel" + MISSING.descriptorString();
    private static final List<ForeignMixinRetarget> RULES = List.of(new ForeignMixinRetarget(
            MODELS, "discoverModelDependencies", SHORTER_NAME, LONGER_NAME, ForeignMixinRetarget.Kind.LONGER_BODY));
    private static final ClassDesc MIXIN_DESC = ClassDesc.of("example.mixin.ModelManagerMixin");
    private static final String LOCAL = "Lcom/llamalad7/mixinextras/sugar/Local;";

    @Test
    void handlerWithTheArgumentsIsCalledThroughOneWithTheHostsArguments() throws ReflectiveOperationException {
        byte[] rewritten = ForeignMixinRetargets.apply(mixin("discoverModelDependencies", true), RULES, game(true));
        MethodTypeDesc added = MethodTypeDesc.of(
                ConstantDescs.CD_void, ConstantDescs.CD_Map, ConstantDescs.CD_String, STANDALONE, CALLBACK, DISCOVERY);
        assertEquals(Map.of("handler$plexusLongerBody" + added.descriptorString(), LONGER_NAME), selectors(rewritten));
        // The @Local moves with its parameter, to the fifth.
        MethodModel handler = ClassFile.of().parse(rewritten).methods().stream()
                .filter(method -> method.methodName().equalsString("handler$plexusLongerBody"))
                .findFirst()
                .orElseThrow();
        List<List<Annotation>> parameters = handler.findAttribute(Attributes.runtimeInvisibleParameterAnnotations())
                .orElseThrow()
                .parameterAnnotations();
        assertEquals(5, parameters.size());
        assertEquals(LOCAL, parameters.get(4).getFirst().className().stringValue());
        assertEquals(List.of(), parameters.get(2));
        // The added handler passes the arguments on without the extra one; the mixin's handler stores them.
        Class<?> type = new ClassLoader(getClass().getClassLoader()) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                byte[] bytes;
                if (name.equals(MIXIN_DESC.packageName() + "." + MIXIN_DESC.displayName())) {
                    bytes = rewritten;
                } else if (name.endsWith("CallbackInfoReturnable")) {
                    bytes = ClassFile.of().build(CALLBACK, builder -> {});
                } else {
                    bytes = ClassFile.of().build(ClassDesc.of(name), builder -> {});
                }
                return defineClass(name, bytes, 0, bytes.length);
            }
        }.loadClass("example.mixin.ModelManagerMixin");
        ClassLoader loader = type.getClassLoader();
        var method = type.getDeclaredMethod(
                "handler$plexusLongerBody",
                Map.class,
                String.class,
                loader.loadClass("example.StandaloneModels"),
                loader.loadClass(CALLBACK.packageName() + ".CallbackInfoReturnable"),
                loader.loadClass("example.ModelDiscovery"));
        method.setAccessible(true);
        method.invoke(null, new TreeMap<>(Map.of("a", 1)), "items", null, null, null);
        assertEquals("{a=1}items", type.getField("seen").get(null));
    }

    @Test
    void handlerWithOnlyTheCallbackOnlyChangesItsSelector() {
        byte[] rewritten = ForeignMixinRetargets.apply(mixin("discoverModelDependencies", false), RULES, game(true));
        MethodTypeDesc callbackOnly = MethodTypeDesc.of(ConstantDescs.CD_void, CALLBACK, DISCOVERY);
        assertEquals(Map.of("handler" + callbackOnly.descriptorString(), LONGER_NAME), selectors(rewritten));
    }

    @Test
    void otherShapesStayAsWritten() {
        byte[] mixin = mixin("discoverModelDependencies", true);
        // MinecraftForge's game: only the shorter form, which holds the body.
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, game(false)));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, name -> Optional.empty()));
        byte[] other = mixin("loadModels", true);
        assertSame(other, ForeignMixinRetargets.apply(other, RULES, game(true)));
    }

    /**
     * fusion's {@code ModelManagerMixin} on NeoForge 26.2 (ADR-0051 136): an {@code @Inject} at {@code HEAD} of the
     * shorter form, whose handler takes the method's arguments and the callback, moves to the head of the longer form,
     * which the host's game calls itself.
     */
    @Test
    void injectionAtTheHeadMovesToTheLongerForm() {
        byte[] rewritten = ForeignMixinRetargets.apply(headMixin(false), RULES, game(true));
        MethodTypeDesc added = MethodTypeDesc.of(
                ConstantDescs.CD_void, ConstantDescs.CD_Map, ConstantDescs.CD_String, STANDALONE, CALLBACK);
        assertEquals(Map.of("handler$plexusLongerBody" + added.descriptorString(), LONGER_NAME), selectors(rewritten));
    }

    /** A head injection with a captured local stays as written: the local could name another value at the new head. */
    @Test
    void injectionAtTheHeadWithALocalStaysAsWritten() {
        byte[] mixin = headMixin(true);
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, game(true)));
        byte[] plain = headMixin(false);
        assertSame(plain, ForeignMixinRetargets.apply(plain, RULES, game(false)));
    }

    /** {@code locals = NO_CAPTURE} captures nothing, so the injection moves; any other capture stays as written. */
    @Test
    void injectionAtTheHeadWithNoCaptureWrittenOutMoves() {
        byte[] none = headMixin(false, "NO_CAPTURE");
        assertNotSame(none, ForeignMixinRetargets.apply(none, RULES, game(true)));
        byte[] captures = headMixin(false, "CAPTURE_FAILHARD");
        assertSame(captures, ForeignMixinRetargets.apply(captures, RULES, game(true)));
    }

    /**
     * A mixin of {@code ModelManager} with a static {@code @Inject} handler at {@code HEAD} of {@code
     * discoverModelDependencies}, taking {@code (Map, String, CallbackInfoReturnable)} and, with {@code local}, a
     * MixinExtras {@code @Local ModelDiscovery} after them.
     */
    private static byte[] headMixin(boolean local) {
        return headMixin(local, null);
    }

    /** As {@link #headMixin(boolean)}, with the {@code @Inject}'s {@code locals} set to {@code capture} unless null. */
    private static byte[] headMixin(boolean local, String capture) {
        List<ClassDesc> parameters = new ArrayList<>(List.of(ConstantDescs.CD_Map, ConstantDescs.CD_String, CALLBACK));
        List<List<Annotation>> parameterAnnotations = new ArrayList<>(List.of(List.of(), List.of(), List.of()));
        if (local) {
            parameters.add(DISCOVERY);
            parameterAnnotations.add(List.of(Annotation.of(ClassDesc.ofDescriptor(LOCAL))));
        }
        Annotation at = Annotation.of(
                ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/At;"),
                AnnotationElement.ofString("value", "HEAD"));
        return ClassFile.of().build(MIXIN_DESC, type -> {
            type.withFlags(ClassFile.ACC_PUBLIC);
            type.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                    ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/Mixin;"),
                    AnnotationElement.of("value", AnnotationValue.ofArray(AnnotationValue.ofClass(MODELS_DESC))))));
            type.withMethod(
                    "handler",
                    MethodTypeDesc.of(ConstantDescs.CD_void, parameters),
                    ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC,
                    builder -> builder.with(RuntimeVisibleAnnotationsAttribute.of(Annotation.of(
                                    ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/Inject;"),
                                    injectElements(at, capture))))
                            .with(RuntimeInvisibleParameterAnnotationsAttribute.of(parameterAnnotations))
                            .withCode(CodeBuilder::return_));
        });
    }

    private static List<AnnotationElement> injectElements(Annotation at, String capture) {
        List<AnnotationElement> elements = new ArrayList<>(List.of(
                AnnotationElement.of(
                        "method", AnnotationValue.ofArray(AnnotationValue.ofString("discoverModelDependencies"))),
                AnnotationElement.of("at", AnnotationValue.ofArray(AnnotationValue.ofAnnotation(at)))));
        if (capture != null) {
            elements.add(AnnotationElement.of(
                    "locals",
                    AnnotationValue.ofEnum(
                            ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/callback/LocalCapture;"),
                            capture)));
        }
        return elements;
    }

    /**
     * The patched class: with {@code neoForge}, the shorter form calls the longer one with null, which holds the body;
     * without, only the shorter form, with the body.
     */
    private static Function<String, Optional<byte[]>> game(boolean neoForge) {
        byte[] models = ClassFile.of().build(MODELS_DESC, type -> {
            int flags = ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC;
            if (neoForge) {
                type.withMethodBody("discoverModelDependencies", SHORTER, flags, code -> {
                    code.aload(0);
                    code.aload(1);
                    code.aconst_null();
                    code.invokestatic(MODELS_DESC, "discoverModelDependencies", LONGER);
                    code.areturn();
                });
                type.withMethodBody("discoverModelDependencies", LONGER, flags, ForeignMixinLongerBodiesTest::body);
            } else {
                type.withMethodBody("discoverModelDependencies", SHORTER, flags, ForeignMixinLongerBodiesTest::body);
            }
        });
        return name -> name.equals(MODELS) ? Optional.of(models) : Optional.empty();
    }

    private static void body(CodeBuilder code) {
        code.aconst_null();
        code.invokevirtual(DISCOVERY, "missingModel", MISSING);
        code.areturn();
    }

    /**
     * A mixin of {@code ModelManager} with a static {@code @Inject} handler into {@code method} before {@code
     * missingModel}: with {@code arguments}, {@code (Map, String, CallbackInfoReturnable, @Local ModelDiscovery)},
     * which stores its first two arguments in {@code seen}; without, only the callback and the local.
     */
    private static byte[] mixin(String method, boolean arguments) {
        List<ClassDesc> parameters = new ArrayList<>();
        if (arguments) {
            parameters.addAll(List.of(ConstantDescs.CD_Map, ConstantDescs.CD_String));
        }
        parameters.addAll(List.of(CALLBACK, DISCOVERY));
        MethodTypeDesc descriptor = MethodTypeDesc.of(ConstantDescs.CD_void, parameters);
        List<List<Annotation>> parameterAnnotations = new ArrayList<>();
        for (int i = 0; i < parameters.size() - 1; i++) {
            parameterAnnotations.add(List.of());
        }
        parameterAnnotations.add(List.of(Annotation.of(ClassDesc.ofDescriptor(LOCAL))));
        Annotation at = Annotation.of(
                ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/At;"),
                AnnotationElement.ofString("value", "INVOKE"),
                AnnotationElement.ofString("target", MISSING_CALL));
        return ClassFile.of().build(MIXIN_DESC, type -> {
            type.withFlags(ClassFile.ACC_PUBLIC);
            type.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                    ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/Mixin;"),
                    AnnotationElement.of("value", AnnotationValue.ofArray(AnnotationValue.ofClass(MODELS_DESC))))));
            type.withField("seen", ConstantDescs.CD_String, ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC);
            type.withMethod(
                    "handler",
                    descriptor,
                    ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC,
                    builder -> builder.with(RuntimeVisibleAnnotationsAttribute.of(Annotation.of(
                                    ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/Inject;"),
                                    AnnotationElement.of(
                                            "method", AnnotationValue.ofArray(AnnotationValue.ofString(method))),
                                    AnnotationElement.of(
                                            "at", AnnotationValue.ofArray(AnnotationValue.ofAnnotation(at))))))
                            .with(RuntimeInvisibleParameterAnnotationsAttribute.of(parameterAnnotations))
                            .withCode(code -> {
                                if (arguments) {
                                    code.aload(0);
                                    code.invokevirtual(
                                            ConstantDescs.CD_Object,
                                            "toString",
                                            MethodTypeDesc.of(ConstantDescs.CD_String));
                                    code.aload(1);
                                    code.invokevirtual(
                                            ConstantDescs.CD_String,
                                            "concat",
                                            MethodTypeDesc.of(ConstantDescs.CD_String, ConstantDescs.CD_String));
                                    code.putstatic(MIXIN_DESC, "seen", ConstantDescs.CD_String);
                                }
                                code.return_();
                            }));
        });
    }

    /** Each method with an {@code @Inject}, by name and descriptor, with its one {@code method} selector. */
    private static Map<String, String> selectors(byte[] mixin) {
        Map<String, String> result = new java.util.HashMap<>();
        for (MethodModel method : ClassFile.of().parse(mixin).methods()) {
            for (Annotation annotation : method.findAttribute(Attributes.runtimeVisibleAnnotations())
                    .map(RuntimeVisibleAnnotationsAttribute::annotations)
                    .orElse(List.of())) {
                ForeignMixinRetargets.soleSelector(annotation)
                        .ifPresent(call -> result.put(
                                method.methodName().stringValue()
                                        + method.methodType().stringValue(),
                                call.name() + (call.descriptor() == null ? "" : call.descriptor())));
            }
        }
        return result;
    }
}
