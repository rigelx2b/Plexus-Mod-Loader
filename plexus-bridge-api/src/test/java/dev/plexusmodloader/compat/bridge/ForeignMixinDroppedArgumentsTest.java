package dev.plexusmodloader.compat.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassBuilder;
import java.lang.classfile.ClassFile;
import java.lang.classfile.MethodModel;
import java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * ADR-0051 114: Fusion's mixin of MinecraftForge's {@code ModelBlockRenderer.tesselateBlock} with the block's model data
 * moves to NeoForge's form without it; a handler with the method's arguments gets the rule's value for the data.
 */
class ForeignMixinDroppedArgumentsTest {

    private static final String RENDERER = "example/Renderer";
    private static final ClassDesc RENDERER_DESC = ClassDesc.ofInternalName(RENDERER);
    private static final ClassDesc CALLBACK_INFO =
            ClassDesc.ofInternalName("org/spongepowered/asm/mixin/injection/callback/CallbackInfo");
    private static final ClassDesc MIXIN_DESC = ClassDesc.of("example.mixin.RendererMixin");
    private static final ClassDesc DATA = ClassDesc.of("java.lang.CharSequence");
    private static final MethodTypeDesc HOST =
            MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_String, ConstantDescs.CD_long);
    private static final MethodTypeDesc LONGER = HOST.insertParameterTypes(2, DATA);
    private static final String LONGER_NAME = "draw" + LONGER.descriptorString();
    private static final String HOST_NAME = "draw" + HOST.descriptorString();
    private static final String VALUE = "L" + Values.class.getName().replace('.', '/') + ";data"
            + MethodTypeDesc.of(DATA, ConstantDescs.CD_String, ConstantDescs.CD_long)
                    .descriptorString();
    private static final List<ForeignMixinRetarget> RULES = List.of(new ForeignMixinRetarget(
            RENDERER, "draw", LONGER_NAME, HOST_NAME + "#" + VALUE, ForeignMixinRetarget.Kind.DROPPED_ARGUMENT));

    private static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    private static final String EXPRESSION = "Lcom/llamalad7/mixinextras/injector/ModifyExpressionValue;";
    private static final ClassDesc SHADOW = ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/Shadow;");

    /** The rule's value: what the host's form would work out from its own arguments. */
    public static final class Values {
        private Values() {}

        public static CharSequence data(String name, long seed) {
            return name + seed + "!";
        }
    }

    @Test
    void handlerWithTheArgumentsGetsTheRulesValue() throws ReflectiveOperationException {
        byte[] rewritten = ForeignMixinRetargets.apply(
                mixin(type -> handler(type, INJECT, LONGER_NAME, handler(LONGER))), RULES, game(false));
        assertEquals(
                Map.of("handler$plexusWithoutArgument" + handler(HOST).descriptorString(), HOST_NAME),
                selectors(rewritten));
        Class<?> type = load(rewritten);
        Class<?> callback = type.getClassLoader().loadClass(CALLBACK_INFO.packageName() + ".CallbackInfo");
        var added = type.getDeclaredMethod("handler$plexusWithoutArgument", String.class, long.class, callback);
        added.setAccessible(true);
        added.invoke(null, "stone", 7L, null);
        // The mixin's own handler stored its arguments: the host's two, then the value.
        assertEquals("stone7stone7!", type.getField("seen").get(null));
    }

    @Test
    void handlersWithoutTheArgumentOnlyChangeTheirSelector() {
        MethodTypeDesc expression = MethodTypeDesc.of(ConstantDescs.CD_String, ConstantDescs.CD_String);
        assertEquals(
                Map.of("handler" + expression.descriptorString(), HOST_NAME),
                selectors(ForeignMixinRetargets.apply(
                        mixin(type -> handler(type, EXPRESSION, LONGER_NAME, expression)), RULES, game(false))));
        MethodTypeDesc callbackOnly = MethodTypeDesc.of(ConstantDescs.CD_void, CALLBACK_INFO);
        assertEquals(
                Map.of("handler" + callbackOnly.descriptorString(), HOST_NAME),
                selectors(ForeignMixinRetargets.apply(
                        mixin(type -> handler(type, INJECT, LONGER_NAME, callbackOnly)), RULES, game(false))));
    }

    @Test
    void shadowAndTheMixinsCallsOfItTakeTheHostsForm() throws ReflectiveOperationException {
        byte[] rewritten = ForeignMixinRetargets.apply(
                mixin(ForeignMixinDroppedArgumentsTest::shadowAndCaller), RULES, game(false));
        var model = ClassFile.of().parse(rewritten);
        assertTrue(model.methods().stream()
                .anyMatch(method -> method.methodName().equalsString("draw")
                        && method.methodType().equalsString(HOST.descriptorString())));
        assertTrue(model.methods().stream()
                .noneMatch(method -> method.methodType().equalsString(LONGER.descriptorString())));
        List<String> calls = model.methods().stream()
                .filter(method -> method.methodName().equalsString("caller"))
                .flatMap(method -> method.code().orElseThrow().elementList().stream())
                .filter(InvokeInstruction.class::isInstance)
                .map(InvokeInstruction.class::cast)
                .filter(invoke -> invoke.name().equalsString("draw"))
                .map(invoke -> invoke.type().stringValue())
                .toList();
        assertEquals(List.of(HOST.descriptorString()), calls);
        // The class verifies, and the call reaches the shadow's body, which Mixin would have replaced.
        Class<?> type = load(rewritten);
        Object mixin = type.getConstructor().newInstance();
        InvocationTargetException thrown = assertThrows(
                InvocationTargetException.class, () -> type.getMethod("caller").invoke(mixin));
        assertInstanceOf(AssertionError.class, thrown.getCause());
    }

    @Test
    void otherShapesStayAsWritten() {
        byte[] mixin = mixin(type -> handler(type, INJECT, LONGER_NAME, handler(LONGER)));
        // MinecraftForge's own game has the longer form.
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, game(true)));
        // A handler with more than the method's arguments.
        byte[] local = mixin(type ->
                handler(type, INJECT, LONGER_NAME, handler(LONGER.insertParameterTypes(3, ConstantDescs.CD_int))));
        assertSame(local, ForeignMixinRetargets.apply(local, RULES, game(false)));
        // Another injector whose handler takes the dropped argument.
        byte[] takesData =
                mixin(type -> handler(type, EXPRESSION, LONGER_NAME, MethodTypeDesc.of(ConstantDescs.CD_String, DATA)));
        assertSame(takesData, ForeignMixinRetargets.apply(takesData, RULES, game(false)));
        // A last argument of two slots is not one a rule drops.
        MethodTypeDesc wide = HOST.insertParameterTypes(2, ConstantDescs.CD_long);
        List<ForeignMixinRetarget> wideRule = List.of(new ForeignMixinRetarget(
                RENDERER,
                "draw",
                "draw" + wide.descriptorString(),
                HOST_NAME + "#" + VALUE.replace(")Ljava/lang/CharSequence;", ")J"),
                ForeignMixinRetarget.Kind.DROPPED_ARGUMENT));
        byte[] wideMixin = mixin(type -> handler(type, INJECT, "draw" + wide.descriptorString(), handler(wide)));
        assertSame(wideMixin, ForeignMixinRetargets.apply(wideMixin, wideRule, game(false)));
        // A call of the longer form that no shadow declares is the mixin's own method.
        byte[] unshadowed = mixin(type ->
                type.withMethodBody("caller", MethodTypeDesc.of(ConstantDescs.CD_void), ClassFile.ACC_PUBLIC, code -> {
                    code.aload(0).ldc("a").lconst_1().aconst_null();
                    code.invokevirtual(MIXIN_DESC, "draw", LONGER);
                    code.return_();
                }));
        assertSame(unshadowed, ForeignMixinRetargets.apply(unshadowed, RULES, game(false)));
    }

    private static MethodTypeDesc handler(MethodTypeDesc target) {
        return target.insertParameterTypes(target.parameterCount(), CALLBACK_INFO);
    }

    /** The patched class: MinecraftForge's shapes with {@code forge}, otherwise NeoForge's. */
    private static Function<String, Optional<byte[]>> game(boolean forge) {
        byte[] renderer = ClassFile.of().build(RENDERER_DESC, type -> {
            type.withMethodBody("draw", HOST, ClassFile.ACC_PUBLIC, code -> code.return_());
            if (forge) {
                type.withMethodBody("draw", LONGER, ClassFile.ACC_PUBLIC, code -> code.return_());
            }
        });
        return name -> name.equals(RENDERER) ? Optional.of(renderer) : Optional.empty();
    }

    /** A mixin of {@code Renderer} with a public constructor, a field {@code seen} and what {@code body} adds. */
    private static byte[] mixin(Consumer<ClassBuilder> body) {
        return ClassFile.of().build(MIXIN_DESC, type -> {
            type.withFlags(ClassFile.ACC_PUBLIC);
            type.withField("seen", ConstantDescs.CD_String, ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC);
            type.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                    ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/Mixin;"),
                    AnnotationElement.of("value", AnnotationValue.ofArray(AnnotationValue.ofClass(RENDERER_DESC))))));
            type.withMethodBody(
                    ConstantDescs.INIT_NAME,
                    ConstantDescs.MTD_void,
                    ClassFile.ACC_PUBLIC,
                    code -> code.aload(0)
                            .invokespecial(ConstantDescs.CD_Object, ConstantDescs.INIT_NAME, ConstantDescs.MTD_void)
                            .return_());
            body.accept(type);
        });
    }

    /**
     * A static handler; one with {@link #LONGER}'s arguments and the callback stores them in {@code seen}. Its {@code
     * at} is not read by these rules.
     */
    private static void handler(ClassBuilder type, String injector, String method, MethodTypeDesc handler) {
        type.withMethod(
                "handler",
                handler,
                ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC,
                builder -> builder.with(RuntimeVisibleAnnotationsAttribute.of(Annotation.of(
                                ClassDesc.ofDescriptor(injector),
                                AnnotationElement.of(
                                        "method", AnnotationValue.ofArray(AnnotationValue.ofString(method))))))
                        .withCode(code -> {
                            if (handler.equals(handler(LONGER))) {
                                code.aload(0);
                                code.lload(1);
                                append(code, ConstantDescs.CD_long);
                                code.aload(3);
                                append(code, ConstantDescs.CD_Object);
                                code.putstatic(MIXIN_DESC, "seen", ConstantDescs.CD_String);
                            }
                            if (handler.returnType().equals(ConstantDescs.CD_void)) {
                                code.return_();
                            } else {
                                code.aconst_null();
                                code.areturn();
                            }
                        }));
    }

    /** A {@code @Shadow} of the longer form, which throws, and a public {@code caller} that calls it. */
    private static void shadowAndCaller(ClassBuilder type) {
        ClassDesc error = ClassDesc.of("java.lang.AssertionError");
        type.withMethod(
                "draw",
                LONGER,
                ClassFile.ACC_PRIVATE,
                builder -> builder.with(RuntimeVisibleAnnotationsAttribute.of(Annotation.of(SHADOW)))
                        .withCode(code -> code.new_(error)
                                .dup()
                                .invokespecial(error, ConstantDescs.INIT_NAME, ConstantDescs.MTD_void)
                                .athrow()));
        type.withMethodBody("caller", MethodTypeDesc.of(ConstantDescs.CD_void), ClassFile.ACC_PUBLIC, code -> {
            code.aload(0).ldc("a").lconst_1().aconst_null();
            code.invokevirtual(MIXIN_DESC, "draw", LONGER);
            code.return_();
        });
    }

    private static void append(java.lang.classfile.CodeBuilder code, ClassDesc type) {
        code.invokestatic(ConstantDescs.CD_String, "valueOf", MethodTypeDesc.of(ConstantDescs.CD_String, type));
        code.invokevirtual(
                ConstantDescs.CD_String, "concat", MethodTypeDesc.of(ConstantDescs.CD_String, ConstantDescs.CD_String));
    }

    private Class<?> load(byte[] rewritten) throws ClassNotFoundException {
        return new ClassLoader(getClass().getClassLoader()) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                byte[] bytes = name.equals("example.mixin.RendererMixin")
                        ? rewritten
                        : ClassFile.of().build(CALLBACK_INFO, builder -> {});
                return defineClass(name, bytes, 0, bytes.length);
            }
        }.loadClass("example.mixin.RendererMixin");
    }

    /** The {@code method} selector of each method with an injector, by the method's name and descriptor. */
    private static Map<String, String> selectors(byte[] mixin) {
        Map<String, String> selectors = new TreeMap<>();
        for (MethodModel method : ClassFile.of().parse(mixin).methods()) {
            method.findAttribute(Attributes.runtimeVisibleAnnotations())
                    .map(attribute -> attribute.annotations().getFirst())
                    .filter(annotation -> !annotation.className().equalsString(SHADOW.descriptorString()))
                    .ifPresent(annotation -> selectors.put(
                            method.methodName().stringValue()
                                    + method.methodType().stringValue(),
                            annotation.elements().stream()
                                    .filter(element -> element.name().equalsString("method"))
                                    .map(element -> ((AnnotationValue.OfString)
                                                    ((AnnotationValue.OfArray) element.value())
                                                            .values()
                                                            .getFirst())
                                            .stringValue())
                                    .findFirst()
                                    .orElseThrow()));
        }
        return selectors;
    }
}
