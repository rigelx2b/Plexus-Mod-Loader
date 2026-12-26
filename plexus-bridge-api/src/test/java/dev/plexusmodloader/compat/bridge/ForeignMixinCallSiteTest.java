package dev.plexusmodloader.compat.bridge;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * {@link ForeignMixinRetarget.Kind#CALL_SITE} (ADR-0051 133), on the shape of JourneyMap's {@code ClientHooksMixin}: an
 * {@code @Inject} at {@code HEAD} of Forge's {@code ForgeLayerInstance.drawScreen(graphics, x, y, partialTick)}, which
 * Forge's {@code Gui} calls where NeoForge's calls {@code ClientHooks.extractScreen(screen, layers, graphics, x, y,
 * partialTick)}, with a {@code @Shadow} of {@code screen()}.
 */
class ForeignMixinCallSiteTest {

    private static final String LIBRARY = "example/LayerInstance";
    private static final String GUI = "example/Gui";
    private static final ClassDesc CALLBACK =
            ClassDesc.ofInternalName("org/spongepowered/asm/mixin/injection/callback/CallbackInfo");
    private static final ClassDesc OPERATION =
            ClassDesc.ofInternalName("com/llamalad7/mixinextras/injector/wrapoperation/Operation");
    private static final MethodTypeDesc DRAW = MethodTypeDesc.of(
            ConstantDescs.CD_void,
            ConstantDescs.CD_String,
            ConstantDescs.CD_int,
            ConstantDescs.CD_int,
            ConstantDescs.CD_float);
    private static final MethodTypeDesc EXTRACT = MethodTypeDesc.of(
            ConstantDescs.CD_void,
            ConstantDescs.CD_Object,
            ConstantDescs.CD_List,
            ConstantDescs.CD_String,
            ConstantDescs.CD_int,
            ConstantDescs.CD_int,
            ConstantDescs.CD_float);
    private static final MethodTypeDesc RENDER =
            MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_Object, ConstantDescs.CD_boolean);
    private static final MethodTypeDesc SCREEN = MethodTypeDesc.of(ConstantDescs.CD_Object);
    private static final String CALL = "Lexample/Hooks;extractScreen" + EXTRACT.descriptorString();
    private static final ClassDesc MIXIN_DESC = ClassDesc.of("example.mixin.HooksMixin");

    private static List<ForeignMixinRetarget> rules(String map) {
        return List.of(new ForeignMixinRetarget(
                LIBRARY,
                "drawScreen",
                "drawScreen" + DRAW.descriptorString(),
                "L" + GUI + ";render" + RENDER.descriptorString() + "#" + CALL + "#" + map,
                ForeignMixinRetarget.Kind.CALL_SITE));
    }

    /** With an instance handler, and with a static one, as for a static library method (ADR-0051 161). */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void theMixinMovesToTheHostClassAroundTheCall(boolean isStatic) throws ReflectiveOperationException {
        byte[] rewritten = ForeignMixinRetargets.apply(mixin(true, isStatic), rules("2,3,4,5"), game(1, true));
        ClassModel model = ClassFile.of().parse(rewritten);
        Annotation mixin = model.findAttribute(Attributes.runtimeInvisibleAnnotations())
                .orElseThrow()
                .annotations()
                .getFirst();
        assertEquals(
                List.of("Lexample/Gui;"),
                ForeignMixinRetargets.values(
                                ForeignMixinRetargets.element(mixin, "value").orElseThrow())
                        .stream()
                        .map(value ->
                                ((AnnotationValue.OfClass) value).className().stringValue())
                        .toList());
        assertEquals(
                1500,
                ((AnnotationValue.OfInt)
                                ForeignMixinRetargets.element(mixin, "priority").orElseThrow())
                        .intValue());
        List<String> injectors = new ArrayList<>();
        for (MethodModel method : model.methods()) {
            for (Annotation annotation : method.findAttribute(Attributes.runtimeVisibleAnnotations())
                    .map(RuntimeVisibleAnnotationsAttribute::annotations)
                    .orElse(List.of())) {
                if (ForeignMixinRetargets.element(annotation, "method").isEmpty()) {
                    continue;
                }
                injectors.add(method.methodName().stringValue()
                        + method.methodType().stringValue() + " "
                        + annotation.className().stringValue() + " "
                        + ((AnnotationValue.OfString)
                                        ForeignMixinRetargets.values(ForeignMixinRetargets.element(annotation, "method")
                                                        .orElseThrow())
                                                .getFirst())
                                .stringValue());
            }
        }
        List<ClassDesc> wrapper = new ArrayList<>(EXTRACT.parameterList());
        wrapper.add(OPERATION);
        assertEquals(
                List.of("pre$plexusCallSite"
                        + MethodTypeDesc.of(ConstantDescs.CD_void, wrapper).descriptorString()
                        + " Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation; render"
                        + RENDER.descriptorString()),
                injectors);

        ClassLoader loader = new ClassLoader(getClass().getClassLoader()) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                byte[] bytes = switch (name) {
                    case "example.mixin.HooksMixin" -> rewritten;
                    case "org.spongepowered.asm.mixin.injection.callback.CallbackInfo" -> callbackInfo();
                    case "com.llamalad7.mixinextras.injector.wrapoperation.Operation" -> operation();
                    default -> throw new ClassNotFoundException(name);
                };
                return defineClass(name, bytes, 0, bytes.length);
            }
        };
        Class<?> type = loader.loadClass("example.mixin.HooksMixin");
        Class<?> operation = loader.loadClass(OPERATION.packageName() + ".Operation");
        List<Object> called = new ArrayList<>();
        Object proxy = Proxy.newProxyInstance(loader, new Class<?>[] {operation}, (self, method, arguments) -> {
            called.addAll(List.of((Object[]) arguments[0]));
            return null;
        });
        var wrap = type.getDeclaredMethod(
                "pre$plexusCallSite",
                Object.class,
                List.class,
                String.class,
                int.class,
                int.class,
                float.class,
                operation);
        wrap.setAccessible(true);
        wrap.invoke(type.getConstructor().newInstance(), "screen", List.of("layer"), "graphics", 3, 4, 0.5f, proxy);
        assertArrayEquals(new Object[] {"graphics", 3, 4, 0.5f, true}, (Object[])
                type.getDeclaredField("LAST").get(null));
        assertEquals(List.of("screen", List.of("layer"), "graphics", 3, 4, 0.5f), called);
    }

    /**
     * A host class without the method, one that calls twice, a map whose types differ, a map that is not numbers, a
     * shadow the host's class does not have, and the same mixin without the shadow, which moves.
     */
    @Test
    void otherShapesStayAsWritten() {
        byte[] mixin = mixin(true, false);
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, rules("2,3,4,5"), name -> Optional.empty()));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, rules("2,3,4,5"), game(2, true)));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, rules("2,3,4,0"), game(1, true)));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, rules("2,3,x,5"), game(1, true)));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, rules("2,3,4,5"), game(1, false)));
        // Without the shadow, the host's class need not have screen().
        byte[] unshadowed = mixin(false, false);
        assertNotSame(unshadowed, ForeignMixinRetargets.apply(unshadowed, rules("2,3,4,5"), game(1, false)));
    }

    /** {@code Gui} whose {@code render} calls {@code extractScreen} {@code calls} times, with {@code screen()} or not. */
    private static Function<String, Optional<byte[]>> game(int calls, boolean screen) {
        byte[] gui = ClassFile.of().build(ClassDesc.ofInternalName(GUI), type -> {
            type.withMethodBody("render", RENDER, ClassFile.ACC_PUBLIC, code -> {
                for (int i = 0; i < calls; i++) {
                    code.aconst_null();
                    code.aconst_null();
                    code.aconst_null();
                    code.iconst_0();
                    code.iconst_0();
                    code.fconst_0();
                    code.invokestatic(ClassDesc.of("example.Hooks"), "extractScreen", EXTRACT);
                }
                code.return_();
            });
            if (screen) {
                type.withMethodBody("screen", SCREEN, ClassFile.ACC_PUBLIC, code -> {
                    code.aconst_null();
                    code.areturn();
                });
            }
        });
        return name -> name.equals(GUI) ? Optional.of(gui) : Optional.empty();
    }

    /**
     * {@code @Mixin(value = LayerInstance.class, priority = 1500)} with a handler {@code pre(String, int, int, float,
     * CallbackInfo)} at {@code HEAD} of {@code drawScreen}, which puts its values (and whether it got a callback) in
     * {@code LAST}, and, when {@code shadow}, a {@code @Shadow} of {@code screen()}.
     */
    private static byte[] mixin(boolean shadow, boolean isStatic) {
        List<ClassDesc> parameters = new ArrayList<>(DRAW.parameterList());
        parameters.add(CALLBACK);
        MethodTypeDesc handler = MethodTypeDesc.of(ConstantDescs.CD_void, parameters);
        Annotation inject = Annotation.of(
                ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/Inject;"),
                AnnotationElement.of(
                        "method",
                        AnnotationValue.ofArray(AnnotationValue.ofString("drawScreen" + DRAW.descriptorString()))),
                AnnotationElement.of(
                        "at",
                        AnnotationValue.ofArray(AnnotationValue.ofAnnotation(Annotation.of(
                                ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/At;"),
                                AnnotationElement.ofString("value", "HEAD"))))));
        ClassDesc objects = ConstantDescs.CD_Object.arrayType();
        return ClassFile.of().build(MIXIN_DESC, type -> {
            type.withFlags(ClassFile.ACC_PUBLIC);
            type.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                    ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/Mixin;"),
                    AnnotationElement.of(
                            "value",
                            AnnotationValue.ofArray(AnnotationValue.ofClass(ClassDesc.ofInternalName(LIBRARY)))),
                    AnnotationElement.ofInt("priority", 1500),
                    AnnotationElement.ofBoolean("remap", false))));
            type.withField("LAST", objects, ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC);
            type.withMethodBody(ConstantDescs.INIT_NAME, ConstantDescs.MTD_void, ClassFile.ACC_PUBLIC, code -> {
                code.aload(0);
                code.invokespecial(ConstantDescs.CD_Object, ConstantDescs.INIT_NAME, ConstantDescs.MTD_void);
                code.return_();
            });
            if (shadow) {
                type.withMethod(
                        "screen",
                        SCREEN,
                        ClassFile.ACC_PROTECTED,
                        builder -> builder.with(RuntimeVisibleAnnotationsAttribute.of(
                                        Annotation.of(ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/Shadow;"))))
                                .withCode(code -> {
                                    code.aconst_null();
                                    code.areturn();
                                }));
            }
            type.withMethod(
                    "pre",
                    handler,
                    ClassFile.ACC_PRIVATE | (isStatic ? ClassFile.ACC_STATIC : 0),
                    builder -> builder.with(RuntimeVisibleAnnotationsAttribute.of(inject))
                            .withCode(code -> {
                                MethodTypeDesc box = MethodTypeDesc.of(ConstantDescs.CD_Integer, ConstantDescs.CD_int);
                                code.iconst_5();
                                code.anewarray(ConstantDescs.CD_Object);
                                code.dup();
                                code.iconst_0();
                                code.aload(code.parameterSlot(0));
                                code.aastore();
                                code.dup();
                                code.iconst_1();
                                code.iload(code.parameterSlot(1));
                                code.invokestatic(ConstantDescs.CD_Integer, "valueOf", box);
                                code.aastore();
                                code.dup();
                                code.iconst_2();
                                code.iload(code.parameterSlot(2));
                                code.invokestatic(ConstantDescs.CD_Integer, "valueOf", box);
                                code.aastore();
                                code.dup();
                                code.iconst_3();
                                code.fload(code.parameterSlot(3));
                                code.invokestatic(
                                        ConstantDescs.CD_Float,
                                        "valueOf",
                                        MethodTypeDesc.of(ConstantDescs.CD_Float, ConstantDescs.CD_float));
                                code.aastore();
                                code.dup();
                                code.iconst_4();
                                code.aload(code.parameterSlot(4));
                                code.instanceOf(CALLBACK);
                                code.invokestatic(
                                        ConstantDescs.CD_Boolean,
                                        "valueOf",
                                        MethodTypeDesc.of(ConstantDescs.CD_Boolean, ConstantDescs.CD_boolean));
                                code.aastore();
                                code.putstatic(MIXIN_DESC, "LAST", objects);
                                code.return_();
                            }));
        });
    }

    /** A stand-in for Mixin's {@code CallbackInfo} with its {@code (String, boolean)} constructor. */
    private static byte[] callbackInfo() {
        return ClassFile.of().build(CALLBACK, type -> {
            type.withFlags(ClassFile.ACC_PUBLIC);
            type.withMethodBody(
                    ConstantDescs.INIT_NAME,
                    MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_String, ConstantDescs.CD_boolean),
                    ClassFile.ACC_PUBLIC,
                    code -> {
                        code.aload(0);
                        code.invokespecial(ConstantDescs.CD_Object, ConstantDescs.INIT_NAME, ConstantDescs.MTD_void);
                        code.return_();
                    });
        });
    }

    /** A stand-in for MixinExtras' {@code Operation} interface. */
    private static byte[] operation() {
        return ClassFile.of().build(OPERATION, type -> {
            type.withFlags(ClassFile.ACC_PUBLIC | ClassFile.ACC_INTERFACE | ClassFile.ACC_ABSTRACT);
            type.withMethod(
                    "call",
                    MethodTypeDesc.of(ConstantDescs.CD_Object, ConstantDescs.CD_Object.arrayType()),
                    ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT | ClassFile.ACC_VARARGS,
                    builder -> {});
        });
    }
}
