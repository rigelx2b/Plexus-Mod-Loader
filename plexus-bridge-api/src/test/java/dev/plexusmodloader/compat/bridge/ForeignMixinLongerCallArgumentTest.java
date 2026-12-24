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
import java.lang.classfile.attribute.RuntimeInvisibleParameterAnnotationsAttribute;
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
 * {@link ForeignMixinRetarget.Kind#LONGER_CALL} for a {@code @ModifyArg} (ADR-0051 171), on the shape of Fusion's {@code
 * PackMixin}: it changes argument 3 of the {@code Pack$Metadata} constructor in {@code Pack.readPackMetadata}, where
 * NeoForge calls the constructor that also takes a {@code boolean}.
 */
class ForeignMixinLongerCallArgumentTest {

    private static final String PACK = "example/Pack";
    private static final ClassDesc METADATA = ClassDesc.of("example.Pack$Metadata");
    private static final ClassDesc LIST = ClassDesc.of("java.util.List");
    private static final MethodTypeDesc SHORTER = MethodTypeDesc.of(
            ConstantDescs.CD_void, ConstantDescs.CD_String, ConstantDescs.CD_int, ConstantDescs.CD_String, LIST);
    private static final MethodTypeDesc LONGER = SHORTER.insertParameterTypes(4, ConstantDescs.CD_boolean);
    private static final String REPLACED = METADATA.descriptorString() + "<init>" + SHORTER.descriptorString();
    private static final String REPLACEMENT = METADATA.descriptorString() + "<init>" + LONGER.descriptorString();
    private static final List<ForeignMixinRetarget> RULES = List.of(new ForeignMixinRetarget(
            PACK, "readPackMetadata", REPLACED, REPLACEMENT, ForeignMixinRetarget.Kind.LONGER_CALL));

    private static final MethodTypeDesc ONE_ARGUMENT = MethodTypeDesc.of(LIST, LIST);
    /** Fusion's handler: the argument, then two {@code @Local} parameters. */
    private static final MethodTypeDesc WITH_LOCALS =
            MethodTypeDesc.of(LIST, LIST, ConstantDescs.CD_Object, ConstantDescs.CD_String);

    private static final ClassDesc LOCAL = ClassDesc.of("com.llamalad7.mixinextras.sugar.Local");
    private static final ClassDesc MODIFY_ARG =
            ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/ModifyArg;");
    private static final ClassDesc AT = ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/At;");

    @Test
    void theArgumentsHandlerMovesToTheLongerConstructor() {
        byte[] mixin = mixin(ONE_ARGUMENT, LOCAL, index(3));
        assertEquals(Optional.of(REPLACEMENT), atTarget(ForeignMixinRetargets.apply(mixin, RULES, game(true))));
    }

    /** The index, the handler and its {@code @Local} annotations stay: the shared arguments have the same places. */
    @Test
    void aHandlerWithLocalsMovesAndKeepsEverythingElse() {
        byte[] mixin = mixin(WITH_LOCALS, LOCAL, index(3));
        byte[] moved = ForeignMixinRetargets.apply(mixin, RULES, game(true));
        assertEquals(Optional.of(REPLACEMENT), atTarget(moved));
        MethodModel handler = ClassFile.of().parse(moved).methods().getFirst();
        assertEquals(WITH_LOCALS, handler.methodTypeSymbol());
        assertEquals(
                2,
                handler
                        .findAttribute(Attributes.runtimeInvisibleParameterAnnotations())
                        .orElseThrow()
                        .parameterAnnotations()
                        .stream()
                        .filter(annotations -> !annotations.isEmpty())
                        .count());
        // Only the target changed: with the old one put back, the class is the one the mod's jar has.
        List<ForeignMixinRetarget> back = List.of(new ForeignMixinRetarget(
                PACK, "readPackMetadata", REPLACEMENT, REPLACED, ForeignMixinRetarget.Kind.LONGER_CALL));
        assertSame(moved, ForeignMixinRetargets.apply(moved, back, game(true)));
        assertArrayEquals(moved, ForeignMixinRetargets.apply(moved, RULES, game(true)));
    }

    /** MinecraftForge's game and vanilla's call the shorter constructor: the mixin fits as it is. */
    @Test
    void aGameThatCallsTheShorterConstructorLeavesTheMixinAsItIs() {
        byte[] mixin = mixin(ONE_ARGUMENT, LOCAL, index(3));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, game(false)));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, name -> Optional.empty()));
    }

    /**
     * Without an {@code index} Mixin looks for the one argument of the handler's type, which an added argument may make
     * two; an index of another type or past the shared arguments names no argument the handler was written for.
     */
    @Test
    void anIndexThatDoesNotNameTheHandlersArgumentMovesNothing() {
        for (List<AnnotationElement> elements :
                List.<List<AnnotationElement>>of(List.of(), index(-1), index(0), index(4))) {
            byte[] mixin = mixin(ONE_ARGUMENT, LOCAL, elements);
            assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, game(true)), elements.toString());
        }
    }

    /** A handler that takes all of the call's arguments would lack the added one. */
    @Test
    void aHandlerWithParametersThatAreNotSugarStays() {
        byte[] otherAnnotation = mixin(WITH_LOCALS, ClassDesc.of("example.Marked"), index(3));
        assertSame(otherAnnotation, ForeignMixinRetargets.apply(otherAnnotation, RULES, game(true)));
        byte[] allArguments = mixin(SHORTER.changeReturnType(LIST), null, index(3));
        assertSame(allArguments, ForeignMixinRetargets.apply(allArguments, RULES, game(true)));
    }

    @Test
    void aSliceOrAShiftStays() {
        List<AnnotationElement> slice = new ArrayList<>(index(3));
        slice.add(AnnotationElement.ofAnnotation(
                "slice",
                Annotation.of(ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/Slice;"), List.of())));
        byte[] sliced = mixin(ONE_ARGUMENT, LOCAL, slice);
        assertSame(sliced, ForeignMixinRetargets.apply(sliced, RULES, game(true)));
        byte[] shifted = mixin(
                ONE_ARGUMENT,
                LOCAL,
                index(3),
                AnnotationElement.of(
                        "shift",
                        AnnotationValue.ofEnum(
                                ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/At$Shift;"), "AFTER")));
        assertSame(shifted, ForeignMixinRetargets.apply(shifted, RULES, game(true)));
    }

    private static List<AnnotationElement> index(int index) {
        return List.of(AnnotationElement.ofInt("index", index));
    }

    /** The patched class: {@code readPackMetadata} makes a {@code Pack$Metadata} with either constructor. */
    private static Function<String, Optional<byte[]>> game(boolean longer) {
        byte[] pack = ClassFile.of()
                .build(
                        ClassDesc.ofInternalName(PACK),
                        type -> type.withMethodBody(
                                "readPackMetadata",
                                MethodTypeDesc.of(METADATA),
                                ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC,
                                code -> {
                                    code.new_(METADATA);
                                    code.dup();
                                    code.aconst_null();
                                    code.iconst_0();
                                    code.aconst_null();
                                    code.aconst_null();
                                    if (longer) {
                                        code.iconst_1();
                                    }
                                    code.invokespecial(METADATA, "<init>", longer ? LONGER : SHORTER);
                                    code.areturn();
                                }));
        return name -> name.equals(PACK) ? Optional.of(pack) : Optional.empty();
    }

    /**
     * A mixin of {@code Pack} with one static {@code @ModifyArg} handler at {@code INVOKE} the shorter constructor, whose
     * parameters after the first have {@code annotation} when it is not null.
     */
    private static byte[] mixin(
            MethodTypeDesc handler, ClassDesc annotation, List<AnnotationElement> elements, AnnotationElement... at) {
        List<AnnotationElement> point = new ArrayList<>(
                List.of(AnnotationElement.ofString("value", "INVOKE"), AnnotationElement.ofString("target", REPLACED)));
        point.addAll(List.of(at));
        List<AnnotationElement> modifyArg = new ArrayList<>(List.of(
                AnnotationElement.of("method", AnnotationValue.ofArray(AnnotationValue.ofString("readPackMetadata"))),
                AnnotationElement.ofAnnotation("at", Annotation.of(AT, point))));
        modifyArg.addAll(elements);
        List<List<Annotation>> parameters = new ArrayList<>();
        for (int i = 0; i < handler.parameterCount(); i++) {
            parameters.add(i == 0 || annotation == null ? List.of() : List.of(Annotation.of(annotation)));
        }
        return ClassFile.of().build(ClassDesc.of("example.mixin.PackMixin"), type -> {
            type.withFlags(ClassFile.ACC_PUBLIC);
            type.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                    ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/Mixin;"),
                    AnnotationElement.of(
                            "value",
                            AnnotationValue.ofArray(AnnotationValue.ofClass(ClassDesc.ofInternalName(PACK)))))));
            type.withMethod(
                    "change",
                    handler,
                    ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC,
                    builder -> builder.with(RuntimeVisibleAnnotationsAttribute.of(Annotation.of(MODIFY_ARG, modifyArg)))
                            .with(RuntimeInvisibleParameterAnnotationsAttribute.of(parameters))
                            .withCode(ForeignMixinLongerCallArgumentTest::returnFirst));
        });
    }

    private static void returnFirst(CodeBuilder code) {
        code.aload(0);
        code.areturn();
    }

    /** The {@code target} of the {@code @At} of the mixin's one injector. */
    private static Optional<String> atTarget(byte[] mixin) {
        Annotation injector = ClassFile.of()
                .parse(mixin)
                .methods()
                .getFirst()
                .findAttribute(Attributes.runtimeVisibleAnnotations())
                .orElseThrow()
                .annotations()
                .getFirst();
        return ForeignMixinRetargets.element(injector, "at")
                .map(value -> ((AnnotationValue.OfAnnotation) value).annotation())
                .flatMap(at -> ForeignMixinRetargets.element(at, "target"))
                .map(value -> ((AnnotationValue.OfString) value).stringValue());
    }
}
