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
 * {@link ForeignMixinRetarget.Kind#LONGER_CALL} (ADR-0051 98), on the shape of supermartijn642corelib's {@code
 * RecipeManagerMixin}: an {@code @Inject} after {@code scanDirectory} in {@code RecipeManager.prepare}, where NeoForge's
 * {@code prepare} calls {@code scanDirectoryWithModifier}, which takes one more argument.
 */
class ForeignMixinLongerCallTest {

    private static final String RECIPES = "net/minecraft/world/item/crafting/RecipeManager";
    private static final String LISTENER = "net/minecraft/server/packs/resources/SimpleJsonResourceReloadListener";
    private static final ClassDesc LISTENER_DESC = ClassDesc.ofInternalName(LISTENER);
    private static final ClassDesc MAP = ClassDesc.of("java.util.Map");
    private static final ClassDesc CONSUMER = ClassDesc.of("java.util.function.Consumer");
    private static final MethodTypeDesc SCAN_TYPE = MethodTypeDesc.of(ConstantDescs.CD_void, MAP);
    private static final MethodTypeDesc SCAN_WITH_MODIFIER_TYPE =
            MethodTypeDesc.of(ConstantDescs.CD_void, MAP, CONSUMER);
    private static final String SCAN = "L" + LISTENER + ";scanDirectory" + SCAN_TYPE.descriptorString();
    private static final String SCAN_WITH_MODIFIER =
            "L" + LISTENER + ";scanDirectoryWithModifier" + SCAN_WITH_MODIFIER_TYPE.descriptorString();
    private static final List<ForeignMixinRetarget> RULES = List.of(new ForeignMixinRetarget(
            RECIPES, "prepare", SCAN, SCAN_WITH_MODIFIER, ForeignMixinRetarget.Kind.LONGER_CALL));

    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    private static final String AT = "Lorg/spongepowered/asm/mixin/injection/At;";
    private static final ClassDesc SHIFT = ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/At$Shift;");

    @Test
    void injectionAfterTheCallMovesAfterTheLongerCall() {
        byte[] mixin = recipeMixin("prepare", "AFTER");
        assertEquals(Optional.of(SCAN_WITH_MODIFIER), atTarget(ForeignMixinRetargets.apply(mixin, RULES, game(true))));
    }

    @Test
    void injectionBeforeOrAtTheCallDoesNotMove() {
        byte[] before = recipeMixin("prepare", "BEFORE");
        assertSame(before, ForeignMixinRetargets.apply(before, RULES, game(true)));
        byte[] unshifted = recipeMixin("prepare", null);
        assertSame(unshifted, ForeignMixinRetargets.apply(unshifted, RULES, game(true)));
    }

    /** MinecraftForge's shape: {@code prepare} still calls {@code scanDirectory}. */
    @Test
    void targetThatStillCallsTheShorterCallLeavesTheMixinAsItIs() {
        byte[] mixin = recipeMixin("prepare", "AFTER");
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, game(false)));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, name -> Optional.empty()));
    }

    @Test
    void ruleWhoseCallDoesNotExtendTheArgumentsMovesNothing() {
        byte[] mixin = recipeMixin("prepare", "AFTER");
        String otherOwner = "Lexample/Other;scanDirectoryWithModifier" + SCAN_WITH_MODIFIER_TYPE.descriptorString();
        String otherArguments = "L" + LISTENER + ";scanDirectoryWithModifier"
                + MethodTypeDesc.of(ConstantDescs.CD_void, CONSUMER, MAP).descriptorString();
        String otherReturn = "L" + LISTENER + ";scanDirectoryWithModifier"
                + MethodTypeDesc.of(ConstantDescs.CD_int, MAP, CONSUMER).descriptorString();
        for (String replacement : List.of(otherOwner, otherArguments, otherReturn, SCAN)) {
            List<ForeignMixinRetarget> rules = List.of(new ForeignMixinRetarget(
                    RECIPES, "prepare", SCAN, replacement, ForeignMixinRetarget.Kind.LONGER_CALL));
            assertSame(mixin, ForeignMixinRetargets.apply(mixin, rules, game(true)), replacement);
        }
    }

    @Test
    void injectionIntoAnotherMethodIsLeftAsItIs() {
        byte[] mixin = recipeMixin("apply", "AFTER");
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, game(true)));
    }

    /**
     * The patched game: with {@code neoForge}, {@code prepare} calls {@code scanDirectoryWithModifier}; without, it calls
     * {@code scanDirectory}. Either way a bridge {@code prepare} calls the real one.
     */
    private static Function<String, Optional<byte[]>> game(boolean neoForge) {
        byte[] recipes = ClassFile.of().build(ClassDesc.ofInternalName(RECIPES), type -> {
            MethodTypeDesc prepare = MethodTypeDesc.of(ClassDesc.of("java.lang.Iterable"));
            type.withMethodBody("prepare", prepare, ClassFile.ACC_PUBLIC, code -> {
                scan(code, neoForge);
                code.aconst_null();
                code.areturn();
            });
            // As RecipeManager's: a bridge of the same name that calls neither.
            type.withMethodBody(
                    "prepare",
                    MethodTypeDesc.of(ConstantDescs.CD_Object),
                    ClassFile.ACC_PUBLIC | ClassFile.ACC_BRIDGE | ClassFile.ACC_SYNTHETIC,
                    code -> {
                        code.aload(0);
                        code.invokevirtual(ClassDesc.ofInternalName(RECIPES), "prepare", prepare);
                        code.areturn();
                    });
            type.withMethodBody("apply", MethodTypeDesc.of(ConstantDescs.CD_void), ClassFile.ACC_PUBLIC, code -> {
                scan(code, false);
                code.return_();
            });
        });
        return name -> name.equals(RECIPES) ? Optional.of(recipes) : Optional.empty();
    }

    private static void scan(CodeBuilder code, boolean withModifier) {
        code.aconst_null();
        if (withModifier) {
            code.aconst_null();
            code.invokestatic(LISTENER_DESC, "scanDirectoryWithModifier", SCAN_WITH_MODIFIER_TYPE);
        } else {
            code.invokestatic(LISTENER_DESC, "scanDirectory", SCAN_TYPE);
        }
    }

    /** A mixin of {@code RecipeManager} with an {@code @Inject} into {@code method} at {@code INVOKE} {@code scan}. */
    private static byte[] recipeMixin(String method, String shift) {
        List<AnnotationElement> at = new ArrayList<>(
                List.of(AnnotationElement.ofString("value", "INVOKE"), AnnotationElement.ofString("target", SCAN)));
        if (shift != null) {
            at.add(AnnotationElement.of("shift", AnnotationValue.ofEnum(SHIFT, shift)));
        }
        return ClassFile.of().build(ClassDesc.of("example.mixin.RecipeManagerMixin"), type -> {
            type.withFlags(ClassFile.ACC_PUBLIC);
            type.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                    ClassDesc.ofDescriptor(MIXIN),
                    AnnotationElement.of(
                            "value",
                            AnnotationValue.ofArray(AnnotationValue.ofClass(ClassDesc.ofInternalName(RECIPES)))))));
            type.withMethod(
                    "prepare",
                    MethodTypeDesc.of(ConstantDescs.CD_void),
                    ClassFile.ACC_PRIVATE,
                    builder -> builder.with(RuntimeVisibleAnnotationsAttribute.of(Annotation.of(
                                    ClassDesc.ofDescriptor(INJECT),
                                    AnnotationElement.of(
                                            "method", AnnotationValue.ofArray(AnnotationValue.ofString(method))),
                                    AnnotationElement.of(
                                            "at",
                                            AnnotationValue.ofArray(AnnotationValue.ofAnnotation(
                                                    Annotation.of(ClassDesc.ofDescriptor(AT), at)))))))
                            .withCode(CodeBuilder::return_));
        });
    }

    /** The {@code target} of the {@code @At} of the mixin's {@code @Inject}. */
    private static Optional<String> atTarget(byte[] mixin) {
        for (MethodModel method : ClassFile.of().parse(mixin).methods()) {
            Optional<RuntimeVisibleAnnotationsAttribute> visible =
                    method.findAttribute(Attributes.runtimeVisibleAnnotations());
            for (Annotation inject :
                    visible.map(RuntimeVisibleAnnotationsAttribute::annotations).orElse(List.of())) {
                for (AnnotationElement element : inject.elements()) {
                    if (element.name().equalsString("at")
                            && element.value() instanceof AnnotationValue.OfArray array
                            && array.values().getFirst() instanceof AnnotationValue.OfAnnotation point) {
                        return point.annotation().elements().stream()
                                .filter(e -> e.name().equalsString("target"))
                                .map(e -> ((AnnotationValue.OfString) e.value()).stringValue())
                                .findFirst();
                    }
                }
            }
        }
        return Optional.empty();
    }
}
