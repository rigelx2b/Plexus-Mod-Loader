package dev.plexusmodloader.compat.bridge;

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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * {@link ForeignMixinRetarget.Kind#SWAPPED_CALL} (ADR-0051 115), on the shape of Fusion's {@code ModelManagerMixin}: an
 * {@code @Inject} before {@code CuboidModel.fromStream} in a lambda of {@code ModelManager}, capturing a local, where
 * NeoForge's lambda calls {@code UnbakedModelParser.parse} with the same reader instead.
 */
class ForeignMixinSwappedCallTest {

    private static final String MODELS = "net/minecraft/client/resources/model/ModelManager";
    private static final String LAMBDA = "lambda$loadBlockModels$2";
    private static final ClassDesc READER = ClassDesc.of("java.io.Reader");
    private static final ClassDesc CUBOID = ClassDesc.of("example.CuboidModel");
    private static final ClassDesc PARSER = ClassDesc.of("example.UnbakedModelParser");
    private static final ClassDesc UNBAKED = ClassDesc.of("example.UnbakedModel");
    private static final MethodTypeDesc FROM_STREAM = MethodTypeDesc.of(CUBOID, READER);
    private static final MethodTypeDesc PARSE = MethodTypeDesc.of(UNBAKED, READER);
    private static final String FROM_STREAM_CALL = "Lexample/CuboidModel;fromStream" + FROM_STREAM.descriptorString();
    private static final String PARSE_CALL = "Lexample/UnbakedModelParser;parse" + PARSE.descriptorString();
    private static final List<ForeignMixinRetarget> RULES = List.of(new ForeignMixinRetarget(
            MODELS, LAMBDA, FROM_STREAM_CALL, PARSE_CALL, ForeignMixinRetarget.Kind.SWAPPED_CALL));
    private static final ClassDesc SHIFT = ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/At$Shift;");
    private static final ClassDesc CAPTURE =
            ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/callback/LocalCapture;");

    @Test
    void injectionBeforeTheCallMovesToTheHostsCall() {
        for (String shift : new String[] {"BEFORE", "NONE", null}) {
            byte[] mixin = mixin(LAMBDA, shift);
            assertEquals(Optional.of(PARSE_CALL), atTarget(ForeignMixinRetargets.apply(mixin, RULES, game(1))), shift);
        }
    }

    @Test
    void injectionAfterTheCallDoesNotMove() {
        byte[] mixin = mixin(LAMBDA, "AFTER");
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, game(1)));
    }

    /** MinecraftForge's lambda, a lambda that parses twice, or no class at all. */
    @Test
    void otherShapesStayAsWritten() {
        byte[] mixin = mixin(LAMBDA, "BEFORE");
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, game(0)));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, game(2)));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, name -> Optional.empty()));
        byte[] other = mixin("lambda$loadBlockModels$1", "BEFORE");
        assertSame(other, ForeignMixinRetargets.apply(other, RULES, game(1)));
    }

    @Test
    void ruleWhoseCallTakesOtherArgumentsMovesNothing() {
        byte[] mixin = mixin(LAMBDA, "BEFORE");
        String otherArguments = "Lexample/UnbakedModelParser;parse"
                + MethodTypeDesc.of(UNBAKED, READER, ConstantDescs.CD_boolean).descriptorString();
        List<ForeignMixinRetarget> rules = List.of(new ForeignMixinRetarget(
                MODELS, LAMBDA, FROM_STREAM_CALL, otherArguments, ForeignMixinRetarget.Kind.SWAPPED_CALL));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, rules, game(1)));
    }

    /**
     * The patched class: its lambda calls {@code parse} {@code parses} times, and {@code fromStream} once when that is
     * zero (MinecraftForge's lambda).
     */
    private static Function<String, Optional<byte[]>> game(int parses) {
        byte[] models = ClassFile.of()
                .build(
                        ClassDesc.ofInternalName(MODELS),
                        type -> type.withMethodBody(
                                LAMBDA,
                                MethodTypeDesc.of(ConstantDescs.CD_Object, ConstantDescs.CD_Object),
                                ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC | ClassFile.ACC_SYNTHETIC,
                                code -> {
                                    if (parses == 0) {
                                        code.aconst_null();
                                        code.invokestatic(CUBOID, "fromStream", FROM_STREAM);
                                        code.pop();
                                    }
                                    for (int i = 0; i < parses; i++) {
                                        code.aconst_null();
                                        code.invokestatic(PARSER, "parse", PARSE);
                                        code.pop();
                                    }
                                    code.aconst_null();
                                    code.areturn();
                                }));
        return name -> name.equals(MODELS) ? Optional.of(models) : Optional.empty();
    }

    /** A mixin of {@code ModelManager} with an {@code @Inject} into {@code method} at {@code fromStream}. */
    private static byte[] mixin(String method, String shift) {
        List<AnnotationElement> at = new ArrayList<>(List.of(
                AnnotationElement.ofString("value", "INVOKE"), AnnotationElement.ofString("target", FROM_STREAM_CALL)));
        if (shift != null) {
            at.add(AnnotationElement.of("shift", AnnotationValue.ofEnum(SHIFT, shift)));
        }
        Annotation inject = Annotation.of(
                ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/Inject;"),
                AnnotationElement.of(
                        "method",
                        AnnotationValue.ofArray(
                                AnnotationValue.ofString(method + "(Ljava/lang/Object;)Ljava/lang/Object;"))),
                AnnotationElement.of(
                        "at",
                        AnnotationValue.ofArray(AnnotationValue.ofAnnotation(Annotation.of(
                                ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/At;"), at)))),
                AnnotationElement.of("locals", AnnotationValue.ofEnum(CAPTURE, "CAPTURE_FAILHARD")));
        return ClassFile.of().build(ClassDesc.of("example.mixin.ModelManagerMixin"), type -> {
            type.withFlags(ClassFile.ACC_PUBLIC);
            type.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                    ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/Mixin;"),
                    AnnotationElement.of(
                            "value",
                            AnnotationValue.ofArray(AnnotationValue.ofClass(ClassDesc.ofInternalName(MODELS)))))));
            type.withMethod(
                    "deserializeModel",
                    MethodTypeDesc.of(
                            ConstantDescs.CD_void,
                            ConstantDescs.CD_Object,
                            ClassDesc.of("org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable"),
                            ConstantDescs.CD_String),
                    ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC,
                    builder -> builder.with(RuntimeVisibleAnnotationsAttribute.of(inject))
                            .withCode(CodeBuilder::return_));
        });
    }

    /** The {@code target} of the {@code @At} of the mixin's {@code @Inject}. */
    private static Optional<String> atTarget(byte[] mixin) {
        for (MethodModel method : ClassFile.of().parse(mixin).methods()) {
            for (Annotation inject : method.findAttribute(Attributes.runtimeVisibleAnnotations())
                    .map(RuntimeVisibleAnnotationsAttribute::annotations)
                    .orElse(List.of())) {
                Optional<AnnotationValue> points = ForeignMixinRetargets.element(inject, "at");
                if (points.isPresent()
                        && ForeignMixinRetargets.values(points.get()).getFirst()
                                instanceof AnnotationValue.OfAnnotation point) {
                    return ForeignMixinRetargets.element(point.annotation(), "target")
                            .map(value -> ((AnnotationValue.OfString) value).stringValue());
                }
            }
        }
        return Optional.empty();
    }
}
