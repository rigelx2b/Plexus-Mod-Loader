package dev.plexusmodloader.compat.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.MethodModel;
import java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.classfile.constantpool.InterfaceMethodRefEntry;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * {@link ForeignMixinRetarget.Kind#ADDED_ARGUMENT} (ADR-0051 116), on the shape of Fusion's {@code
 * SpriteResourceLoaderMixin}: an interface mixin whose static {@code @Inject} handler takes the lambda's three arguments,
 * the callback and three captured locals, where NeoForge's lambda takes a fourth argument and the lambda MinecraftForge's
 * game has is not there.
 */
class ForeignMixinAddedArgumentTest {

    private static final String LOADER = "net/minecraft/client/renderer/texture/atlas/SpriteResourceLoader";
    private static final ClassDesc CONSTRUCTOR = ClassDesc.of("example.SpriteContentsConstructor");
    private static final ClassDesc CALLBACK =
            ClassDesc.ofInternalName("org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable");
    private static final ClassDesc OPTIONAL = ClassDesc.of("java.util.Optional");
    private static final ClassDesc SET = ClassDesc.of("java.util.Set");
    private static final ClassDesc LIST = ClassDesc.of("java.util.List");
    private static final MethodTypeDesc SHORTER =
            MethodTypeDesc.of(ConstantDescs.CD_Object, SET, ConstantDescs.CD_String, ConstantDescs.CD_Object);
    private static final MethodTypeDesc LONGER = SHORTER.insertParameterTypes(3, CONSTRUCTOR);
    private static final String SHORTER_NAME = "lambda$create$0" + SHORTER.descriptorString();
    private static final String LONGER_NAME = "lambda$create$0" + LONGER.descriptorString();
    private static final String IS_PRESENT = "Ljava/util/Optional;isPresent()Z";
    private static final List<ForeignMixinRetarget> RULES = List.of(new ForeignMixinRetarget(
            LOADER, "lambda$create$0", SHORTER_NAME, LONGER_NAME, ForeignMixinRetarget.Kind.ADDED_ARGUMENT));
    private static final ClassDesc MIXIN_DESC = ClassDesc.of("example.mixin.SpriteResourceLoaderMixin");

    @Test
    void handlerWithTheArgumentsAndLocalsIsCalledThroughOneWithTheHostsArguments() throws ReflectiveOperationException {
        byte[] rewritten = ForeignMixinRetargets.apply(mixin(), RULES, game(true, false));
        MethodTypeDesc added = MethodTypeDesc.of(
                ConstantDescs.CD_void,
                SET,
                ConstantDescs.CD_String,
                ConstantDescs.CD_Object,
                CONSTRUCTOR,
                CALLBACK,
                OPTIONAL,
                OPTIONAL,
                LIST);
        assertEquals(Map.of("handle$plexusLongerBody" + added.descriptorString(), LONGER_NAME), selectors(rewritten));
        // The mixin is an interface: the added handler calls its handler as an interface method.
        MethodModel handler = ClassFile.of().parse(rewritten).methods().stream()
                .filter(method -> method.methodName().equalsString("handle$plexusLongerBody"))
                .findFirst()
                .orElseThrow();
        List<InvokeInstruction> calls = ForeignMixinRetargets.invokes(handler);
        assertEquals(1, calls.size());
        assertTrue(calls.getFirst().method() instanceof InterfaceMethodRefEntry);
        // It passes the arguments and locals on without the extra argument; the mixin's handler puts its second
        // argument and its last local in the set it gets.
        Class<?> type = new ClassLoader(getClass().getClassLoader()) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                byte[] bytes = name.equals("example.mixin.SpriteResourceLoaderMixin")
                        ? rewritten
                        : ClassFile.of().build(ClassDesc.of(name), builder -> {});
                return defineClass(name, bytes, 0, bytes.length);
            }
        }.loadClass("example.mixin.SpriteResourceLoaderMixin");
        ClassLoader loader = type.getClassLoader();
        var method = type.getDeclaredMethod(
                "handle$plexusLongerBody",
                Set.class,
                String.class,
                Object.class,
                loader.loadClass("example.SpriteContentsConstructor"),
                loader.loadClass(CALLBACK.packageName() + ".CallbackInfoReturnable"),
                Optional.class,
                Optional.class,
                List.class);
        method.setAccessible(true);
        Set<Object> seen = new HashSet<>();
        method.invoke(null, seen, "id", null, null, null, Optional.empty(), Optional.empty(), List.of("meta"));
        assertEquals(Set.of("id", List.of("meta")), seen);
    }

    /**
     * MinecraftForge's game (only the shorter lambda), a game with both lambdas (a {@code LONGER_BODY} shape, not this
     * rule's), no class, or an injection into another method.
     */
    @Test
    void otherShapesStayAsWritten() {
        byte[] mixin = mixin();
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, game(false, true)));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, game(true, true)));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, name -> Optional.empty()));
        List<ForeignMixinRetarget> otherReturn = List.of(new ForeignMixinRetarget(
                LOADER,
                "lambda$create$0",
                "lambda$create$0"
                        + SHORTER.changeReturnType(ConstantDescs.CD_String).descriptorString(),
                LONGER_NAME,
                ForeignMixinRetarget.Kind.ADDED_ARGUMENT));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, otherReturn, game(true, false)));
    }

    /** The patched interface, with the longer lambda, the shorter one, or both; each calls {@code isPresent}. */
    private static Function<String, Optional<byte[]>> game(boolean longer, boolean shorter) {
        byte[] loader = ClassFile.of().build(ClassDesc.ofInternalName(LOADER), type -> {
            type.withFlags(ClassFile.ACC_PUBLIC | ClassFile.ACC_INTERFACE | ClassFile.ACC_ABSTRACT);
            int flags = ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC | ClassFile.ACC_SYNTHETIC;
            if (longer) {
                type.withMethodBody("lambda$create$0", LONGER, flags, ForeignMixinAddedArgumentTest::body);
            }
            if (shorter) {
                type.withMethodBody("lambda$create$0", SHORTER, flags, ForeignMixinAddedArgumentTest::body);
            }
        });
        return name -> name.equals(LOADER) ? Optional.of(loader) : Optional.empty();
    }

    private static void body(CodeBuilder code) {
        code.invokestatic(OPTIONAL, "empty", MethodTypeDesc.of(OPTIONAL));
        code.invokevirtual(OPTIONAL, "isPresent", MethodTypeDesc.of(ConstantDescs.CD_boolean));
        code.pop();
        code.aconst_null();
        code.areturn();
    }

    /**
     * An interface mixin of {@code SpriteResourceLoader} with a private static handler {@code (Set, String, Object,
     * CallbackInfoReturnable, Optional, Optional, List)} before {@code isPresent}, capturing locals, which adds its second
     * argument and its last local to its first.
     */
    private static byte[] mixin() {
        MethodTypeDesc descriptor = MethodTypeDesc.of(
                ConstantDescs.CD_void,
                SET,
                ConstantDescs.CD_String,
                ConstantDescs.CD_Object,
                CALLBACK,
                OPTIONAL,
                OPTIONAL,
                LIST);
        Annotation inject = Annotation.of(
                ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/Inject;"),
                AnnotationElement.of("method", AnnotationValue.ofArray(AnnotationValue.ofString(SHORTER_NAME))),
                AnnotationElement.of(
                        "at",
                        AnnotationValue.ofArray(AnnotationValue.ofAnnotation(Annotation.of(
                                ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/At;"),
                                AnnotationElement.ofString("value", "INVOKE"),
                                AnnotationElement.ofString("target", IS_PRESENT),
                                AnnotationElement.of(
                                        "shift",
                                        AnnotationValue.ofEnum(
                                                ClassDesc.ofDescriptor(
                                                        "Lorg/spongepowered/asm/mixin/injection/At$Shift;"),
                                                "BEFORE")))))),
                AnnotationElement.of(
                        "locals",
                        AnnotationValue.ofEnum(
                                ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/callback/LocalCapture;"),
                                "CAPTURE_FAILHARD")));
        MethodTypeDesc add = MethodTypeDesc.of(ConstantDescs.CD_boolean, ConstantDescs.CD_Object);
        return ClassFile.of().build(MIXIN_DESC, type -> {
            type.withFlags(ClassFile.ACC_PUBLIC | ClassFile.ACC_INTERFACE | ClassFile.ACC_ABSTRACT);
            type.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                    ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/Mixin;"),
                    AnnotationElement.of(
                            "value",
                            AnnotationValue.ofArray(AnnotationValue.ofClass(ClassDesc.ofInternalName(LOADER)))))));
            type.withMethod(
                    "handle",
                    descriptor,
                    ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC,
                    builder -> builder.with(RuntimeVisibleAnnotationsAttribute.of(inject))
                            .withCode(code -> {
                                code.aload(0);
                                code.aload(1);
                                code.invokeinterface(SET, "add", add);
                                code.pop();
                                code.aload(0);
                                code.aload(6);
                                code.invokeinterface(SET, "add", add);
                                code.pop();
                                code.return_();
                            }));
        });
    }

    /** Each method with an {@code @Inject}, by name and descriptor, with its one {@code method} selector. */
    private static Map<String, String> selectors(byte[] mixin) {
        Map<String, String> result = new HashMap<>();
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
