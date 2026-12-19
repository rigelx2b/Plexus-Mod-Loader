package dev.plexusmodloader.compat.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * {@link ForeignMixinRetarget.Kind#STAND_IN} (ADR-0051 106), on the shape of supermartijn642corelib's {@code
 * GameDataMixin}: a {@code @ModifyVariable} at the {@code STORE} of Forge's {@code RegisterEvent} and an {@code @Inject}
 * after {@code ObjectHolderRegistry.applyObjectHolders} (two {@code @At}s, an old and a current one), both in Forge's
 * {@code GameData.postRegisterEvents()V}, which Forge on NeoForge never runs.
 */
class ForeignMixinStandInsTest {

    private static final String GAME_DATA = "net/minecraftforge/registries/GameData";
    private static final String STAND_IN = "example/host/standin/ForgeGameData";
    private static final String REGISTER_EVENT = "Lnet/minecraftforge/registries/RegisterEvent;";
    private static final String HOLDERS_BY_PREDICATE =
            "Lnet/minecraftforge/registries/ObjectHolderRegistry;applyObjectHolders(Ljava/util/function/Predicate;)V";
    private static final String HOLDERS =
            "Lnet/minecraftforge/registries/ObjectHolderRegistry;applyObjectHolders(Lnet/minecraft/resources/Identifier;)V";
    private static final String MARKER = "L" + STAND_IN + ";objectHoldersApplied(" + REGISTER_EVENT + ")V";
    private static final List<ForeignMixinRetarget> RULES = List.of(new ForeignMixinRetarget(
            GAME_DATA, "postRegisterEvents", HOLDERS, MARKER, ForeignMixinRetarget.Kind.STAND_IN));

    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final String SHADOW = "Lorg/spongepowered/asm/mixin/Shadow;";
    private static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    private static final String MODIFY_VARIABLE = "Lorg/spongepowered/asm/mixin/injection/ModifyVariable;";
    private static final String AT = "Lorg/spongepowered/asm/mixin/injection/At;";
    private static final ClassDesc SHIFT = ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/At$Shift;");
    private static final ClassDesc EVENT = ClassDesc.ofDescriptor(REGISTER_EVENT);

    @Test
    void movesTheWholeMixinToTheStandIn() {
        byte[] moved = ForeignMixinRetargets.apply(gameDataMixin("postRegisterEvents()V", null, false), RULES, host());
        ClassModel model = ClassFile.of().parse(moved);
        assertEquals(List.of(STAND_IN), mixinTargets(model));
        assertEquals(List.of(HOLDERS_BY_PREDICATE, MARKER), atTargets(model, INJECT));
        assertEquals(List.of("postRegisterEvents()V"), selectors(model, INJECT));
        assertEquals(List.of("postRegisterEvents()V"), selectors(model, MODIFY_VARIABLE));
        assertEquals(List.of(), atTargets(model, MODIFY_VARIABLE));
    }

    @Test
    void selectorWithForgesOwnerNamesTheStandIn() {
        byte[] moved = ForeignMixinRetargets.apply(
                gameDataMixin("L" + GAME_DATA + ";postRegisterEvents()V", null, false), RULES, host());
        assertEquals(
                List.of("L" + STAND_IN + ";postRegisterEvents()V"),
                selectors(ClassFile.of().parse(moved), INJECT));
    }

    /** MinecraftForge's game, or a release whose adapters lack the stand-in: the mixin stays, and the check names it. */
    @Test
    void withoutTheStandInTheMixinStays() {
        byte[] mixin = gameDataMixin("postRegisterEvents()V", null, false);
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, name -> Optional.empty()));
    }

    @Test
    void standInOfAnotherShapeLeavesTheMixin() {
        byte[] mixin = gameDataMixin("postRegisterEvents()V", null, false);
        for (Function<String, Optional<byte[]>> host : List.of(
                standIn(true, 2, false), standIn(true, 1, true), standIn(false, 1, false), standIn(true, 0, false))) {
            assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, host));
        }
    }

    /** A {@code @Shadow} names a member of Forge's class that the stand-in does not have. */
    @Test
    void mixinWithAShadowStays() {
        byte[] mixin = gameDataMixin("postRegisterEvents()V", null, true);
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, host()));
    }

    @Test
    void mixinThatAlsoInjectsElsewhereStays() {
        byte[] mixin = gameDataMixin("postRegisterEvents()V", "revertTo()V", false);
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, host()));
    }

    @Test
    void mixinOfTwoClassesStays() {
        byte[] mixin = ClassFile.of().build(ClassDesc.of("example.mixin.TwoClassesMixin"), type -> {
            type.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                    ClassDesc.ofDescriptor(MIXIN),
                    AnnotationElement.of(
                            "value",
                            AnnotationValue.ofArray(
                                    AnnotationValue.ofClass(ClassDesc.ofInternalName(GAME_DATA)),
                                    AnnotationValue.ofClass(ClassDesc.of("example.Other")))))));
            type.withMethodBody(
                    "postRegisterEvents",
                    MethodTypeDesc.of(ConstantDescs.CD_void, callbackInfo()),
                    ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC,
                    code -> code.return_());
        });
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, host()));
    }

    /**
     * ADR-0051 140, on the shape of Physics Mod's {@code MixinForgeRegistry}: an instance handler at {@code TAIL} of
     * Forge's {@code ForgeRegistry.add}, which compares {@code this} with Forge's registries. It moves only to an instance
     * method of the stand-in; a static stand-in method, which Mixin cannot give an instance handler, leaves it.
     */
    @Test
    void instanceHandlerMovesToAnInstanceMethodOnly() {
        byte[] mixin = registryMixin(false);
        byte[] moved = ForeignMixinRetargets.apply(mixin, REGISTRY_RULES, registryStandIn(false));
        ClassModel model = ClassFile.of().parse(moved);
        assertEquals(List.of(REGISTRY_STAND_IN), mixinTargets(model));
        assertEquals(List.of(ADD), selectors(model, INJECT));
        assertEquals(List.of(), atTargets(model, INJECT));

        assertSame(mixin, ForeignMixinRetargets.apply(mixin, REGISTRY_RULES, registryStandIn(true)));
    }

    /** A static handler does not move to an instance method, nor a mixin whose handlers differ. */
    @Test
    void staticHandlerDoesNotMoveToAnInstanceMethod() {
        byte[] mixin = registryMixin(true);
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, REGISTRY_RULES, registryStandIn(false)));
    }

    private static final String FORGE_REGISTRY = "net/minecraftforge/registries/ForgeRegistry";
    private static final String REGISTRY_STAND_IN = "example/host/standin/ForgeRegistryStandIn";
    private static final String ADD = "add(ILnet/minecraft/resources/Identifier;Ljava/lang/Object;Ljava/lang/String;)I";
    private static final String ADD_CALLBACK = "Lnet/minecraftforge/registries/IForgeRegistry$AddCallback;onAdd("
            + "Lnet/minecraftforge/registries/IForgeRegistryInternal;Lnet/minecraftforge/registries/RegistryManager;I"
            + "Lnet/minecraft/resources/ResourceKey;Ljava/lang/Object;Ljava/lang/Object;)V";
    private static final String ADDED = "L" + REGISTRY_STAND_IN + ";added()V";
    private static final List<ForeignMixinRetarget> REGISTRY_RULES = List.of(
            new ForeignMixinRetarget(FORGE_REGISTRY, "add", ADD_CALLBACK, ADDED, ForeignMixinRetarget.Kind.STAND_IN));

    /** A stand-in with {@code add} (static or not) that calls {@code added()} once. */
    private static Function<String, Optional<byte[]>> registryStandIn(boolean isStatic) {
        byte[] standIn = ClassFile.of().build(ClassDesc.ofInternalName(REGISTRY_STAND_IN), type -> {
            type.withMethodBody(
                    "add",
                    MethodTypeDesc.ofDescriptor(ADD.substring(ADD.indexOf('('))),
                    ClassFile.ACC_PUBLIC | (isStatic ? ClassFile.ACC_STATIC : 0),
                    code -> {
                        code.invokestatic(
                                ClassDesc.ofInternalName(REGISTRY_STAND_IN),
                                "added",
                                MethodTypeDesc.of(ConstantDescs.CD_void));
                        code.iload(isStatic ? 0 : 1);
                        code.ireturn();
                    });
            type.withMethodBody(
                    "added", MethodTypeDesc.of(ConstantDescs.CD_void), ClassFile.ACC_STATIC, code -> code.return_());
        });
        return name -> name.equals(REGISTRY_STAND_IN) ? Optional.of(standIn) : Optional.empty();
    }

    /** Physics Mod's {@code MixinForgeRegistry}: an {@code @Inject} at {@code TAIL} of {@code add}, static or not. */
    private static byte[] registryMixin(boolean staticHandler) {
        ClassDesc returnable = ClassDesc.of("org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable");
        return ClassFile.of().build(ClassDesc.of("example.mixin.MixinForgeRegistry"), type -> {
            type.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                    ClassDesc.ofDescriptor(MIXIN),
                    AnnotationElement.of(
                            "value",
                            AnnotationValue.ofArray(
                                    AnnotationValue.ofClass(ClassDesc.ofInternalName(FORGE_REGISTRY)))))));
            type.withMethod(
                    "add",
                    MethodTypeDesc.of(
                            ConstantDescs.CD_void,
                            ConstantDescs.CD_int,
                            ClassDesc.of("net.minecraft.resources.Identifier"),
                            ConstantDescs.CD_Object,
                            ConstantDescs.CD_String,
                            returnable),
                    ClassFile.ACC_PUBLIC | (staticHandler ? ClassFile.ACC_STATIC : 0),
                    method -> method.with(RuntimeVisibleAnnotationsAttribute.of(Annotation.of(
                                    ClassDesc.ofDescriptor(INJECT),
                                    AnnotationElement.of("at", AnnotationValue.ofArray(at("TAIL", null))),
                                    AnnotationElement.of(
                                            "method", AnnotationValue.ofArray(AnnotationValue.ofString(ADD))),
                                    AnnotationElement.ofBoolean("cancellable", true))))
                            .withCode(code -> code.return_()));
        });
    }

    /** The host: a stand-in whose static {@code postRegisterEvents()V} calls the marker once. */
    private static Function<String, Optional<byte[]>> host() {
        return standIn(true, 1, false);
    }

    private static Function<String, Optional<byte[]>> standIn(boolean isStatic, int markers, boolean callsHolders) {
        byte[] standIn = ClassFile.of().build(ClassDesc.ofInternalName(STAND_IN), type -> {
            type.withMethodBody(
                    "postRegisterEvents",
                    MethodTypeDesc.of(ConstantDescs.CD_void),
                    ClassFile.ACC_PUBLIC | (isStatic ? ClassFile.ACC_STATIC : 0),
                    code -> {
                        code.aconst_null();
                        code.checkcast(EVENT);
                        code.astore(isStatic ? 0 : 1);
                        for (int i = 0; i < markers; i++) {
                            code.aload(isStatic ? 0 : 1);
                            code.invokestatic(
                                    ClassDesc.ofInternalName(STAND_IN),
                                    "objectHoldersApplied",
                                    MethodTypeDesc.of(ConstantDescs.CD_void, EVENT));
                        }
                        if (callsHolders) {
                            code.aconst_null();
                            code.invokestatic(
                                    ClassDesc.of("net.minecraftforge.registries.ObjectHolderRegistry"),
                                    "applyObjectHolders",
                                    MethodTypeDesc.of(
                                            ConstantDescs.CD_void, ClassDesc.of("net.minecraft.resources.Identifier")));
                        }
                        code.return_();
                    });
            type.withMethodBody(
                    "objectHoldersApplied",
                    MethodTypeDesc.of(ConstantDescs.CD_void, EVENT),
                    ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC,
                    code -> code.return_());
        });
        return name -> name.equals(STAND_IN) ? Optional.of(standIn) : Optional.empty();
    }

    /**
     * corelib's {@code GameDataMixin}, with both injectors selecting {@code selector}; with {@code otherSelector}, the
     * {@code @Inject} selects that too; with {@code shadow}, a {@code @Shadow} field.
     */
    private static byte[] gameDataMixin(String selector, String otherSelector, boolean shadow) {
        return ClassFile.of().build(ClassDesc.of("example.mixin.GameDataMixin"), type -> {
            type.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                    ClassDesc.ofDescriptor(MIXIN),
                    AnnotationElement.of(
                            "value",
                            AnnotationValue.ofArray(AnnotationValue.ofClass(ClassDesc.ofInternalName(GAME_DATA)))))));
            type.withField("registerEvent", EVENT, ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC);
            if (shadow) {
                type.withField(
                        "hasInit",
                        ConstantDescs.CD_boolean,
                        field -> field.withFlags(ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC)
                                .with(RuntimeVisibleAnnotationsAttribute.of(
                                        Annotation.of(ClassDesc.ofDescriptor(SHADOW)))));
            }
            type.withMethod(
                    "modifyRegisterEvent",
                    MethodTypeDesc.of(EVENT, EVENT),
                    ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC,
                    method -> method.with(RuntimeVisibleAnnotationsAttribute.of(Annotation.of(
                                    ClassDesc.ofDescriptor(MODIFY_VARIABLE),
                                    AnnotationElement.of(
                                            "method", AnnotationValue.ofArray(AnnotationValue.ofString(selector))),
                                    AnnotationElement.of("at", at("STORE", null)),
                                    AnnotationElement.ofInt("ordinal", 0),
                                    AnnotationElement.ofBoolean("remap", false))))
                            .withCode(code -> {
                                code.aload(0);
                                code.areturn();
                            }));
            List<AnnotationValue> selectors = new ArrayList<>(List.of(AnnotationValue.ofString(selector)));
            if (otherSelector != null) {
                selectors.add(AnnotationValue.ofString(otherSelector));
            }
            type.withMethod(
                    "postRegisterEvents",
                    MethodTypeDesc.of(ConstantDescs.CD_void, callbackInfo()),
                    ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC,
                    method -> method.with(RuntimeVisibleAnnotationsAttribute.of(Annotation.of(
                                    ClassDesc.ofDescriptor(INJECT),
                                    AnnotationElement.of("method", AnnotationValue.ofArray(selectors)),
                                    AnnotationElement.of(
                                            "at",
                                            AnnotationValue.ofArray(
                                                    at("INVOKE", HOLDERS_BY_PREDICATE), at("INVOKE", HOLDERS))),
                                    AnnotationElement.ofBoolean("remap", false),
                                    AnnotationElement.ofInt("require", 1))))
                            .withCode(code -> code.return_()));
        });
    }

    private static AnnotationValue at(String value, String target) {
        List<AnnotationElement> elements = new ArrayList<>(List.of(AnnotationElement.ofString("value", value)));
        if (target != null) {
            elements.add(AnnotationElement.ofString("target", target));
            elements.add(AnnotationElement.of("shift", AnnotationValue.ofEnum(SHIFT, "AFTER")));
        }
        return AnnotationValue.ofAnnotation(Annotation.of(ClassDesc.ofDescriptor(AT), elements));
    }

    private static ClassDesc callbackInfo() {
        return ClassDesc.of("org.spongepowered.asm.mixin.injection.callback.CallbackInfo");
    }

    private static List<String> mixinTargets(ClassModel model) {
        List<String> targets = new ArrayList<>();
        model.findAttribute(Attributes.runtimeInvisibleAnnotations())
                .ifPresent(attribute -> attribute.annotations().stream()
                        .filter(annotation -> annotation.className().equalsString(MIXIN))
                        .forEach(annotation -> ForeignMixinRetargets.element(annotation, "value")
                                .map(ForeignMixinRetargets::values)
                                .orElse(List.of())
                                .forEach(value -> {
                                    String descriptor = ((AnnotationValue.OfClass) value)
                                            .className()
                                            .stringValue();
                                    targets.add(descriptor.substring(1, descriptor.length() - 1));
                                })));
        return targets;
    }

    private static List<String> selectors(ClassModel model, String injector) {
        List<String> selectors = new ArrayList<>();
        injectors(model, injector)
                .forEach(annotation -> ForeignMixinRetargets.element(annotation, "method")
                        .map(ForeignMixinRetargets::values)
                        .orElse(List.of())
                        .forEach(value -> selectors.add(((AnnotationValue.OfString) value).stringValue())));
        return selectors;
    }

    private static List<String> atTargets(ClassModel model, String injector) {
        List<String> targets = new ArrayList<>();
        injectors(model, injector)
                .forEach(annotation -> ForeignMixinRetargets.element(annotation, "at")
                        .map(ForeignMixinRetargets::values)
                        .orElse(List.of())
                        .forEach(value -> ForeignMixinRetargets.element(
                                        ((AnnotationValue.OfAnnotation) value).annotation(), "target")
                                .ifPresent(target -> targets.add(((AnnotationValue.OfString) target).stringValue()))));
        return targets;
    }

    private static List<Annotation> injectors(ClassModel model, String injector) {
        List<Annotation> found = new ArrayList<>();
        for (MethodModel method : model.methods()) {
            method.findAttribute(Attributes.runtimeVisibleAnnotations())
                    .ifPresent(attribute -> attribute.annotations().stream()
                            .filter(annotation -> annotation.className().equalsString(injector))
                            .forEach(found::add));
        }
        return found;
    }
}
