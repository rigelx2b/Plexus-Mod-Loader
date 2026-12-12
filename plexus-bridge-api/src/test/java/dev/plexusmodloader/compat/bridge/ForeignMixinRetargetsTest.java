package dev.plexusmodloader.compat.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.MethodModel;
import java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** ADR-0051 67: Highlighter's injection after {@code itemDecorations} moves after NeoForge's {@code renderSlotContents}. */
class ForeignMixinRetargetsTest {

    private static final String SCREEN = "net/minecraft/client/gui/screens/inventory/AbstractContainerScreen";
    private static final ClassDesc SCREEN_DESC = ClassDesc.ofInternalName(SCREEN);
    private static final ClassDesc GRAPHICS = ClassDesc.ofInternalName("net/minecraft/client/gui/GuiGraphicsExtractor");
    private static final ClassDesc FONT = ClassDesc.ofInternalName("net/minecraft/client/gui/Font");
    private static final ClassDesc STACK = ClassDesc.ofInternalName("net/minecraft/world/item/ItemStack");
    private static final ClassDesc SLOT = ClassDesc.ofInternalName("net/minecraft/world/inventory/Slot");
    private static final ClassDesc CALLBACK_INFO =
            ClassDesc.ofInternalName("org/spongepowered/asm/mixin/injection/callback/CallbackInfo");
    private static final MethodTypeDesc DECORATIONS_TYPE = MethodTypeDesc.of(
            ConstantDescs.CD_void, FONT, STACK, ConstantDescs.CD_int, ConstantDescs.CD_int, ConstantDescs.CD_String);
    private static final MethodTypeDesc CONTENTS_TYPE =
            MethodTypeDesc.of(ConstantDescs.CD_void, GRAPHICS, STACK, SLOT, ConstantDescs.CD_String);
    private static final MethodTypeDesc EXTRACT_SLOT_TYPE =
            MethodTypeDesc.of(ConstantDescs.CD_void, GRAPHICS, SLOT, ConstantDescs.CD_int, ConstantDescs.CD_int);
    private static final String ITEM_DECORATIONS =
            "Lnet/minecraft/client/gui/GuiGraphicsExtractor;itemDecorations" + DECORATIONS_TYPE.descriptorString();
    private static final String RENDER_SLOT_CONTENTS =
            "L" + SCREEN + ";renderSlotContents" + CONTENTS_TYPE.descriptorString();
    private static final List<ForeignMixinRetarget> RULES =
            List.of(new ForeignMixinRetarget(SCREEN, "extractSlot", ITEM_DECORATIONS, RENDER_SLOT_CONTENTS));

    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    private static final String AT = "Lorg/spongepowered/asm/mixin/injection/At;";
    private static final ClassDesc SHIFT = ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/At$Shift;");

    @Test
    void injectionAfterTheMovedCallMovesAfterTheReplacement() {
        byte[] mixin = highlighterMixin(SCREEN, "extractSlot", "AFTER");
        byte[] rewritten = ForeignMixinRetargets.apply(mixin, RULES, game(true));
        assertNotSame(mixin, rewritten);
        assertEquals(Optional.of(RENDER_SLOT_CONTENTS), atTarget(rewritten));
    }

    @Test
    void methodSelectorWithDescriptorIsRead() {
        byte[] mixin = highlighterMixin(SCREEN, "extractSlot" + EXTRACT_SLOT_TYPE.descriptorString(), "AFTER");
        assertEquals(
                Optional.of(RENDER_SLOT_CONTENTS), atTarget(ForeignMixinRetargets.apply(mixin, RULES, game(true))));
    }

    @Test
    void injectionBeforeTheCallDoesNotMove() {
        byte[] before = highlighterMixin(SCREEN, "extractSlot", "BEFORE");
        assertSame(before, ForeignMixinRetargets.apply(before, RULES, game(true)));
        byte[] unshifted = highlighterMixin(SCREEN, "extractSlot", null);
        assertSame(unshifted, ForeignMixinRetargets.apply(unshifted, RULES, game(true)));
    }

    /** MinecraftForge's shape: {@code extractSlot} calls {@code itemDecorations} itself. */
    @Test
    void targetWithAnotherShapeLeavesTheMixinAsItIs() {
        byte[] mixin = highlighterMixin(SCREEN, "extractSlot", "AFTER");
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, game(false)));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, name -> Optional.empty()));
    }

    @Test
    void mixinOfAnotherClassIsLeftAsItIs() {
        byte[] mixin = highlighterMixin("net/minecraft/client/gui/screens/Screen", "extractSlot", "AFTER");
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, game(true)));
    }

    @Test
    void injectionIntoAnotherMethodIsLeftAsItIs() {
        byte[] mixin = highlighterMixin(SCREEN, "renderSlotContents", "AFTER");
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, game(true)));
    }

    @Test
    void noRulesLeaveTheMixinAsItIs() {
        byte[] mixin = highlighterMixin(SCREEN, "extractSlot", "AFTER");
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, List.of(), game(true)));
    }

    /**
     * The patched game: with {@code neoForge}, {@code extractSlot} calls {@code renderSlotContents}, which ends with
     * {@code itemDecorations} (NeoForge's patch); without, {@code extractSlot} calls {@code itemDecorations} itself.
     */
    private static Function<String, Optional<byte[]>> game(boolean neoForge) {
        byte[] screen = ClassFile.of().build(SCREEN_DESC, type -> {
            type.withMethodBody("extractSlot", EXTRACT_SLOT_TYPE, ClassFile.ACC_PUBLIC, code -> {
                if (neoForge) {
                    code.aload(0);
                    code.aload(1);
                    code.aconst_null();
                    code.aload(2);
                    code.aconst_null();
                    code.invokevirtual(SCREEN_DESC, "renderSlotContents", CONTENTS_TYPE);
                } else {
                    decorations(code, 1);
                }
                code.return_();
            });
            type.withMethodBody("renderSlotContents", CONTENTS_TYPE, ClassFile.ACC_PUBLIC, code -> {
                decorations(code, 1);
                code.return_();
            });
        });
        return name -> name.equals(SCREEN) ? Optional.of(screen) : Optional.empty();
    }

    /** {@code graphics.itemDecorations(null, null, 0, 0, null)}, with the graphics in local {@code slot}. */
    private static void decorations(java.lang.classfile.CodeBuilder code, int slot) {
        code.aload(slot);
        code.aconst_null();
        code.aconst_null();
        code.iconst_0();
        code.iconst_0();
        code.aconst_null();
        code.invokevirtual(GRAPHICS, "itemDecorations", DECORATIONS_TYPE);
    }

    /**
     * As Highlighter's {@code AbstractContainerScreenMixin}: a mixin of {@code target} with an {@code @Inject} into
     * {@code method} at {@code INVOKE} {@code itemDecorations}, with {@code shift} (none when null).
     */
    private static byte[] highlighterMixin(String target, String method, String shift) {
        List<AnnotationElement> at = new java.util.ArrayList<>(List.of(
                AnnotationElement.ofString("value", "INVOKE"), AnnotationElement.ofString("target", ITEM_DECORATIONS)));
        if (shift != null) {
            at.add(AnnotationElement.of("shift", AnnotationValue.ofEnum(SHIFT, shift)));
        }
        return ClassFile.of().build(ClassDesc.of("example.mixin.AbstractContainerScreenMixin"), type -> {
            type.withFlags(ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT);
            type.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                    ClassDesc.ofDescriptor(MIXIN),
                    AnnotationElement.of(
                            "value",
                            AnnotationValue.ofArray(AnnotationValue.ofClass(ClassDesc.ofInternalName(target)))))));
            type.withMethod(
                    "highlighter$extractSlot",
                    MethodTypeDesc.of(
                            ConstantDescs.CD_void,
                            GRAPHICS,
                            SLOT,
                            ConstantDescs.CD_int,
                            ConstantDescs.CD_int,
                            CALLBACK_INFO),
                    ClassFile.ACC_PRIVATE,
                    builder -> builder.with(RuntimeVisibleAnnotationsAttribute.of(Annotation.of(
                                    ClassDesc.ofDescriptor(INJECT),
                                    AnnotationElement.of(
                                            "method", AnnotationValue.ofArray(AnnotationValue.ofString(method))),
                                    AnnotationElement.of(
                                            "at",
                                            AnnotationValue.ofArray(AnnotationValue.ofAnnotation(
                                                    Annotation.of(ClassDesc.ofDescriptor(AT), at)))))))
                            .withCode(code -> code.return_()));
        });
    }

    /** The {@code target} of the {@code @At} of the mixin's {@code @Inject}. */
    private static Optional<String> atTarget(byte[] mixin) {
        for (MethodModel method : ClassFile.of().parse(mixin).methods()) {
            Optional<RuntimeVisibleAnnotationsAttribute> visible =
                    method.findAttribute(Attributes.runtimeVisibleAnnotations());
            if (visible.isEmpty()) {
                continue;
            }
            for (Annotation inject : visible.get().annotations()) {
                for (AnnotationElement element : inject.elements()) {
                    if (element.name().equalsString("at")
                            && element.value() instanceof AnnotationValue.OfArray array
                            && array.values().getFirst() instanceof AnnotationValue.OfAnnotation at) {
                        return at.annotation().elements().stream()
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
