package dev.plexusmodloader.compat.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
import java.lang.constant.MethodTypeDesc;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * {@link ForeignMixinRetarget.Kind#RENAMED_FIELD} (ADR-0051 118), on the shape of Physics Mod's {@code
 * MixinParticleResourcesAccessor}: an interface mixin with {@code @Accessor("providersByName")} and {@code
 * @Accessor("spriteSets")}, where NeoForge's {@code ParticleResources} has the map as {@code providers}.
 */
class ForeignMixinRenamedFieldTest {

    private static final String RESOURCES = "net/minecraft/client/particle/ParticleResources";
    private static final String MAP = "Ljava/util/Map;";
    private static final List<ForeignMixinRetarget> RULES = List.of(new ForeignMixinRetarget(
            RESOURCES, "providersByName", MAP, "providers", ForeignMixinRetarget.Kind.RENAMED_FIELD));

    @Test
    void accessorOfTheOldNameNamesTheHostsField() {
        byte[] mixin = ForeignMixinRetargets.apply(mixin(), RULES, game(Map.of("providers", MAP, "spriteSets", MAP)));
        assertEquals(Map.of("getParticleProviders", "providers", "getSpriteSets", "spriteSets"), accessorValues(mixin));
    }

    /** Forge's class, a host field of another type, and no class at all. */
    @Test
    void otherShapesStayAsWritten() {
        byte[] mixin = mixin();
        assertSame(
                mixin,
                ForeignMixinRetargets.apply(mixin, RULES, game(Map.of("providersByName", MAP, "providers", MAP))));
        assertSame(
                mixin,
                ForeignMixinRetargets.apply(
                        mixin, RULES, game(Map.of("providers", "Lit/unimi/dsi/fastutil/ints/Int2ObjectMap;"))));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, name -> Optional.empty()));
    }

    /** The patched class, with a private field of each name and descriptor in {@code fields}. */
    private static Function<String, Optional<byte[]>> game(Map<String, String> fields) {
        byte[] resources = ClassFile.of()
                .build(
                        ClassDesc.ofInternalName(RESOURCES),
                        type -> fields.forEach((name, descriptor) ->
                                type.withField(name, ClassDesc.ofDescriptor(descriptor), ClassFile.ACC_PRIVATE)));
        return name -> name.equals(RESOURCES) ? Optional.of(resources) : Optional.empty();
    }

    /** An interface mixin of {@code ParticleResources} with two getters. */
    private static byte[] mixin() {
        return ClassFile.of().build(ClassDesc.of("example.mixin.ParticleResourcesAccessor"), type -> {
            type.withFlags(ClassFile.ACC_PUBLIC | ClassFile.ACC_INTERFACE | ClassFile.ACC_ABSTRACT);
            type.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                    ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/Mixin;"),
                    AnnotationElement.of(
                            "value",
                            AnnotationValue.ofArray(AnnotationValue.ofClass(ClassDesc.ofInternalName(RESOURCES)))))));
            getter(type, "getParticleProviders", "providersByName");
            getter(type, "getSpriteSets", "spriteSets");
        });
    }

    private static void getter(java.lang.classfile.ClassBuilder type, String name, String field) {
        type.withMethod(
                name,
                MethodTypeDesc.ofDescriptor("()" + MAP),
                ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT,
                builder -> builder.with(RuntimeVisibleAnnotationsAttribute.of(Annotation.of(
                        ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/gen/Accessor;"),
                        AnnotationElement.ofString("value", field)))));
    }

    /** The {@code value} of each method's {@code @Accessor}, by method name. */
    private static Map<String, String> accessorValues(byte[] mixin) {
        Map<String, String> values = new HashMap<>();
        for (MethodModel method : ClassFile.of().parse(mixin).methods()) {
            for (Annotation accessor : method.findAttribute(Attributes.runtimeVisibleAnnotations())
                    .map(RuntimeVisibleAnnotationsAttribute::annotations)
                    .orElse(List.of())) {
                ForeignMixinRetargets.element(accessor, "value")
                        .ifPresent(value -> values.put(
                                method.methodName().stringValue(), ((AnnotationValue.OfString) value).stringValue()));
            }
        }
        return values;
    }
}
