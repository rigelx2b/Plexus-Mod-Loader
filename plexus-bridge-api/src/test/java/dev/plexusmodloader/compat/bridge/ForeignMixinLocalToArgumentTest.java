package dev.plexusmodloader.compat.bridge;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.MethodModel;
import java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * {@link ForeignMixinRetarget.Kind#LOCAL_TO_ARGUMENT} (ADR-0051 130), on the shape of Physics Mod's {@code
 * MixinServerPlayerInteractionManager}: an {@code @Inject} into {@code removeBlock(pos, canHarvest)} that captures the
 * block state and the result, where NeoForge's {@code removeBlock(pos, state, canHarvest, tool)} takes the state.
 */
class ForeignMixinLocalToArgumentTest {

    private static final String GAME_MODE = "example/GameMode";
    private static final ClassDesc CALLBACK =
            ClassDesc.ofInternalName("org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable");
    private static final ClassDesc TOOL = ClassDesc.of("java.lang.Integer");
    private static final MethodTypeDesc FORGE =
            MethodTypeDesc.of(ConstantDescs.CD_boolean, ConstantDescs.CD_String, ConstantDescs.CD_boolean);
    private static final MethodTypeDesc HOST = MethodTypeDesc.of(
            ConstantDescs.CD_boolean, ConstantDescs.CD_String, ConstantDescs.CD_Object, ConstantDescs.CD_boolean, TOOL);
    private static final String FORGE_NAME = "removeBlock" + FORGE.descriptorString();
    private static final String HOST_NAME = "removeBlock" + HOST.descriptorString();
    private static final String DESTROY = "Ljava/lang/Thread;onSpinWait()V";
    private static final ClassDesc MIXIN_DESC = ClassDesc.of("example.mixin.GameModeMixin");

    private static List<ForeignMixinRetarget> rules(String map) {
        return List.of(new ForeignMixinRetarget(
                GAME_MODE,
                "removeBlock",
                FORGE_NAME,
                HOST_NAME + "#" + map,
                ForeignMixinRetarget.Kind.LOCAL_TO_ARGUMENT));
    }

    @Test
    void newHandlerGivesTheOldOneItsValuesByTheMap() throws ReflectiveOperationException {
        byte[] rewritten = ForeignMixinRetargets.apply(mixin(), rules("0,2,1,4"), game(true, false));
        MethodTypeDesc added = MethodTypeDesc.of(
                ConstantDescs.CD_void,
                ConstantDescs.CD_String,
                ConstantDescs.CD_Object,
                ConstantDescs.CD_boolean,
                TOOL,
                CALLBACK,
                ConstantDescs.CD_boolean);
        assertEquals(Map.of("handle$plexusLongerBody" + added.descriptorString(), HOST_NAME), selectors(rewritten));
        Class<?> type = new ClassLoader(getClass().getClassLoader()) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                byte[] bytes = name.equals("example.mixin.GameModeMixin")
                        ? rewritten
                        : ClassFile.of().build(ClassDesc.of(name), builder -> {});
                return defineClass(name, bytes, 0, bytes.length);
            }
        }.loadClass("example.mixin.GameModeMixin");
        var method = type.getDeclaredMethod(
                "handle$plexusLongerBody",
                String.class,
                Object.class,
                boolean.class,
                Integer.class,
                type.getClassLoader().loadClass(CALLBACK.packageName() + ".CallbackInfoReturnable"),
                boolean.class);
        method.setAccessible(true);
        method.invoke(null, "pos", "state", true, 7, null, false);
        assertArrayEquals(new Object[] {"pos", true, "state", false}, (Object[])
                type.getDeclaredField("LAST").get(null));
    }

    /** Forge's game, a game with both forms, no class, a map whose types differ, and a map with a gap. */
    @Test
    void otherShapesStayAsWritten() {
        byte[] mixin = mixin();
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, rules("0,2,1,4"), game(false, true)));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, rules("0,2,1,4"), game(true, true)));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, rules("0,2,1,4"), name -> Optional.empty()));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, rules("0,1,2,4"), game(true, false)));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, rules("0,2,1,5"), game(true, false)));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, rules("0,2,x"), game(true, false)));
    }

    /** The patched class with the host's form, Forge's, or both; each calls {@code onSpinWait}. */
    private static Function<String, Optional<byte[]>> game(boolean host, boolean forge) {
        byte[] gameMode = ClassFile.of().build(ClassDesc.ofInternalName(GAME_MODE), type -> {
            if (host) {
                type.withMethodBody("removeBlock", HOST, ClassFile.ACC_PRIVATE, ForeignMixinLocalToArgumentTest::body);
            }
            if (forge) {
                type.withMethodBody("removeBlock", FORGE, ClassFile.ACC_PRIVATE, ForeignMixinLocalToArgumentTest::body);
            }
        });
        return name -> name.equals(GAME_MODE) ? Optional.of(gameMode) : Optional.empty();
    }

    private static void body(CodeBuilder code) {
        code.invokestatic(ClassDesc.of("java.lang.Thread"), "onSpinWait", MethodTypeDesc.of(ConstantDescs.CD_void));
        code.iconst_0();
        code.ireturn();
    }

    /**
     * A mixin with a private static handler {@code (String pos, boolean canHarvest, CallbackInfoReturnable, Object
     * state, boolean removed)} before {@code onSpinWait}, capturing locals, which puts its values in {@code LAST}.
     */
    private static byte[] mixin() {
        MethodTypeDesc descriptor = MethodTypeDesc.of(
                ConstantDescs.CD_void,
                ConstantDescs.CD_String,
                ConstantDescs.CD_boolean,
                CALLBACK,
                ConstantDescs.CD_Object,
                ConstantDescs.CD_boolean);
        Annotation inject = Annotation.of(
                ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/Inject;"),
                AnnotationElement.of("method", AnnotationValue.ofArray(AnnotationValue.ofString("removeBlock"))),
                AnnotationElement.of(
                        "at",
                        AnnotationValue.ofArray(AnnotationValue.ofAnnotation(Annotation.of(
                                ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/At;"),
                                AnnotationElement.ofString("value", "INVOKE"),
                                AnnotationElement.ofString("target", DESTROY))))),
                AnnotationElement.of(
                        "locals",
                        AnnotationValue.ofEnum(
                                ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/callback/LocalCapture;"),
                                "CAPTURE_FAILHARD")));
        ClassDesc objects = ConstantDescs.CD_Object.arrayType();
        MethodTypeDesc box = MethodTypeDesc.of(ConstantDescs.CD_Boolean, ConstantDescs.CD_boolean);
        return ClassFile.of().build(MIXIN_DESC, type -> {
            type.withFlags(ClassFile.ACC_PUBLIC);
            type.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                    ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/Mixin;"),
                    AnnotationElement.of(
                            "value",
                            AnnotationValue.ofArray(AnnotationValue.ofClass(ClassDesc.ofInternalName(GAME_MODE)))))));
            type.withField("LAST", objects, ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC);
            type.withMethod(
                    "handle",
                    descriptor,
                    ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC,
                    builder -> builder.with(RuntimeVisibleAnnotationsAttribute.of(inject))
                            .withCode(code -> {
                                code.iconst_4();
                                code.anewarray(ConstantDescs.CD_Object);
                                code.dup();
                                code.iconst_0();
                                code.aload(0);
                                code.aastore();
                                code.dup();
                                code.iconst_1();
                                code.iload(1);
                                code.invokestatic(ConstantDescs.CD_Boolean, "valueOf", box);
                                code.aastore();
                                code.dup();
                                code.iconst_2();
                                code.aload(3);
                                code.aastore();
                                code.dup();
                                code.iconst_3();
                                code.iload(4);
                                code.invokestatic(ConstantDescs.CD_Boolean, "valueOf", box);
                                code.aastore();
                                code.putstatic(MIXIN_DESC, "LAST", objects);
                                code.return_();
                            }));
        });
    }

    /** The one {@code method} selector of each method's {@code @Inject}, by the method's name and descriptor. */
    private static Map<String, String> selectors(byte[] mixin) {
        Map<String, String> found = new HashMap<>();
        for (MethodModel method : ClassFile.of().parse(mixin).methods()) {
            for (Annotation annotation : method.findAttribute(Attributes.runtimeVisibleAnnotations())
                    .map(RuntimeVisibleAnnotationsAttribute::annotations)
                    .orElse(List.of())) {
                ForeignMixinRetargets.element(annotation, "method")
                        .map(ForeignMixinRetargets::values)
                        .ifPresent(values -> found.put(
                                method.methodName().stringValue()
                                        + method.methodType().stringValue(),
                                ((AnnotationValue.OfString) values.getFirst()).stringValue()));
            }
        }
        return found;
    }
}
