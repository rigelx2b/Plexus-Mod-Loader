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
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * ADR-0051 73: Sound Physics Remastered's {@code @ModifyArg} at {@code Multimap.put} in {@code SoundEngine.play} moves
 * into NeoForge 26.3.0.119's {@code playWithoutEvent}, which holds {@code play}'s old body.
 */
class ForeignMixinMovedBodyTest {

    private static final String ENGINE = "net/minecraft/client/sounds/SoundEngine";
    private static final ClassDesc ENGINE_DESC = ClassDesc.ofInternalName(ENGINE);
    private static final ClassDesc SOUND =
            ClassDesc.ofInternalName("net/minecraft/client/resources/sounds/SoundInstance");
    private static final ClassDesc RESULT =
            ClassDesc.ofInternalName("net/minecraft/client/sounds/SoundEngine$PlayResult");
    private static final ClassDesc MULTIMAP = ClassDesc.ofInternalName("com/google/common/collect/Multimap");
    private static final MethodTypeDesc PLAY_TYPE = MethodTypeDesc.of(RESULT, SOUND);
    private static final MethodTypeDesc PUT_TYPE =
            MethodTypeDesc.of(ConstantDescs.CD_boolean, ConstantDescs.CD_Object, ConstantDescs.CD_Object);
    private static final String PUT = "Lcom/google/common/collect/Multimap;put(Ljava/lang/Object;Ljava/lang/Object;)Z";
    private static final String HELPER = "playWithoutEvent" + PLAY_TYPE.descriptorString();
    private static final List<ForeignMixinRetarget> RULES =
            List.of(new ForeignMixinRetarget(ENGINE, "play", PUT, HELPER, ForeignMixinRetarget.Kind.MOVED_BODY));

    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final String MODIFY_ARG = "Lorg/spongepowered/asm/mixin/injection/ModifyArg;";
    private static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    private static final String AT = "Lorg/spongepowered/asm/mixin/injection/At;";

    @Test
    void injectorAtTheMovedCallMovesIntoTheHelper() {
        byte[] mixin = soundMixin(MODIFY_ARG, "play", PUT, false);
        byte[] rewritten = ForeignMixinRetargets.apply(mixin, RULES, game(Shape.MOVED));
        assertNotSame(mixin, rewritten);
        assertEquals(Optional.of("playWithoutEvent"), selector(rewritten));
    }

    @Test
    void selectorWithDescriptorKeepsIt() {
        byte[] mixin = soundMixin(MODIFY_ARG, "play" + PLAY_TYPE.descriptorString(), PUT, false);
        assertEquals(Optional.of(HELPER), selector(ForeignMixinRetargets.apply(mixin, RULES, game(Shape.MOVED))));
    }

    /** NeoForge 26.3.0.98 and MinecraftForge: {@code play} makes the call itself. */
    @Test
    void methodThatStillMakesTheCallIsLeftAsItIs() {
        byte[] mixin = soundMixin(MODIFY_ARG, "play", PUT, false);
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, game(Shape.VANILLA)));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, name -> Optional.empty()));
    }

    @Test
    void helperWithAnotherStaticnessIsNotUsed() {
        byte[] mixin = soundMixin(MODIFY_ARG, "play", PUT, false);
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, game(Shape.STATIC_HELPER)));
    }

    @Test
    void injectorAtAnotherCallOrCapturingLocalsIsLeftAsItIs() {
        byte[] other = soundMixin(
                MODIFY_ARG,
                "play",
                "Lcom/google/common/collect/Multimap;remove(Ljava/lang/Object;Ljava/lang/Object;)Z",
                false);
        assertSame(other, ForeignMixinRetargets.apply(other, RULES, game(Shape.MOVED)));
        byte[] locals = soundMixin(INJECT, "play", PUT, true);
        assertSame(locals, ForeignMixinRetargets.apply(locals, RULES, game(Shape.MOVED)));
    }

    @Test
    void injectWithoutLocalsMovesToo() {
        byte[] mixin = soundMixin(INJECT, "play", PUT, false);
        assertEquals(
                Optional.of("playWithoutEvent"),
                selector(ForeignMixinRetargets.apply(mixin, RULES, game(Shape.MOVED))));
    }

    private enum Shape {
        /** {@code play} calls {@code Multimap.put} itself. */
        VANILLA,
        /** NeoForge 26.3.0.119: {@code play} calls {@code playWithoutEvent}, which calls {@code Multimap.put}. */
        MOVED,
        /** As {@link #MOVED}, but the helper is static. */
        STATIC_HELPER
    }

    private static Function<String, Optional<byte[]>> game(Shape shape) {
        byte[] engine = ClassFile.of().build(ENGINE_DESC, type -> {
            type.withMethodBody("play", PLAY_TYPE, ClassFile.ACC_PUBLIC, code -> {
                if (shape == Shape.VANILLA) {
                    put(code);
                    code.aconst_null();
                } else if (shape == Shape.MOVED) {
                    code.aload(0);
                    code.aload(1);
                    code.invokevirtual(ENGINE_DESC, "playWithoutEvent", PLAY_TYPE);
                } else {
                    code.aload(1);
                    code.invokestatic(ENGINE_DESC, "playWithoutEvent", MethodTypeDesc.of(RESULT, SOUND));
                }
                code.areturn();
            });
            if (shape != Shape.VANILLA) {
                int flags = ClassFile.ACC_PRIVATE | (shape == Shape.STATIC_HELPER ? ClassFile.ACC_STATIC : 0);
                type.withMethodBody("playWithoutEvent", PLAY_TYPE, flags, code -> {
                    put(code);
                    code.aconst_null();
                    code.areturn();
                });
            }
        });
        return name -> name.equals(ENGINE) ? Optional.of(engine) : Optional.empty();
    }

    /** {@code ((Multimap) null).put(null, null)}, result dropped. */
    private static void put(CodeBuilder code) {
        code.aconst_null();
        code.aconst_null();
        code.aconst_null();
        code.invokeinterface(MULTIMAP, "put", PUT_TYPE);
        code.pop();
    }

    /**
     * A mixin of {@code SoundEngine} with one injector of {@code type} into {@code method} at {@code INVOKE} {@code
     * target}; with {@code locals}, the injector also has a {@code locals} element.
     */
    private static byte[] soundMixin(String type, String method, String target, boolean locals) {
        Annotation at = Annotation.of(
                ClassDesc.ofDescriptor(AT),
                AnnotationElement.ofString("value", "INVOKE"),
                AnnotationElement.ofString("target", target));
        List<AnnotationElement> elements = new ArrayList<>();
        elements.add(AnnotationElement.of("method", AnnotationValue.ofArray(AnnotationValue.ofString(method))));
        elements.add(AnnotationElement.of(
                "at",
                type.equals(MODIFY_ARG)
                        ? AnnotationValue.ofAnnotation(at)
                        : AnnotationValue.ofArray(AnnotationValue.ofAnnotation(at))));
        if (type.equals(MODIFY_ARG)) {
            elements.add(AnnotationElement.ofInt("index", 1));
        }
        if (locals) {
            elements.add(AnnotationElement.of(
                    "locals",
                    AnnotationValue.ofEnum(
                            ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/callback/LocalCapture;"),
                            "CAPTURE_FAILHARD")));
        }
        return ClassFile.of().build(ClassDesc.of("example.mixin.SoundSystemMixin"), mixin -> {
            mixin.withFlags(ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT);
            mixin.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                    ClassDesc.ofDescriptor(MIXIN),
                    AnnotationElement.of("value", AnnotationValue.ofArray(AnnotationValue.ofClass(ENGINE_DESC))))));
            mixin.withMethod(
                    "handler",
                    MethodTypeDesc.of(ConstantDescs.CD_Object, ConstantDescs.CD_Object),
                    ClassFile.ACC_PRIVATE,
                    builder -> builder.with(RuntimeVisibleAnnotationsAttribute.of(
                                    Annotation.of(ClassDesc.ofDescriptor(type), elements)))
                            .withCode(code -> {
                                code.aload(1);
                                code.areturn();
                            }));
        });
    }

    /** The one {@code method} selector of the mixin's injector. */
    private static Optional<String> selector(byte[] mixin) {
        for (MethodModel method : ClassFile.of().parse(mixin).methods()) {
            Optional<RuntimeVisibleAnnotationsAttribute> visible =
                    method.findAttribute(Attributes.runtimeVisibleAnnotations());
            if (visible.isEmpty()) {
                continue;
            }
            for (Annotation injector : visible.get().annotations()) {
                for (AnnotationElement element : injector.elements()) {
                    if (element.name().equalsString("method")
                            && element.value() instanceof AnnotationValue.OfArray array
                            && array.values().getFirst() instanceof AnnotationValue.OfString name) {
                        return Optional.of(name.stringValue());
                    }
                }
            }
        }
        return Optional.empty();
    }
}
