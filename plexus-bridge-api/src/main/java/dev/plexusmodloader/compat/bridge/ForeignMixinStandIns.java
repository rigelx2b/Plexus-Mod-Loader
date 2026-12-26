package dev.plexusmodloader.compat.bridge;

import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.Attribute;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.constant.ClassDesc;
import java.lang.reflect.AccessFlag;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * Moves a mixin of another loader's own class to the host's stand-in for it ({@link
 * ForeignMixinRetarget.Kind#STAND_IN}, ADR-0051 106).
 *
 * <p>The mixin moves when its {@code @Mixin} names the rule's {@code targetClass} and no other class; its superclass is
 * {@code Object} and it implements nothing; every method and field annotation of Mixin's or MixinExtras' packages is
 * {@code @Unique} or an injector whose {@code method} selectors all name the rule's {@code method} (with or without a
 * descriptor, with no owner or {@code targetClass}); and the stand-in, the owner of the rule's {@code replacement}, is a
 * class of the host's patched game with exactly one method of that name (and descriptor, when a selector gives one). That
 * method is {@code static} exactly when the mixin's handlers are, as Mixin requires of a handler and its target (all
 * handlers {@code static}, as for Forge's {@code GameData.postRegisterEvents()}, or none, as for an instance method of
 * Forge's {@code ForgeRegistry}, ADR-0051 140), calls {@code replacement} exactly once and never calls {@code
 * replaced}. A {@code @Shadow},
 * {@code @Overwrite}, accessor or invoker names a member of {@code targetClass} the stand-in does not have, so such a mixin
 * stays as written.
 *
 * <p>Then the {@code @Mixin} names the stand-in, a selector that named {@code targetClass} as its owner names the
 * stand-in, and each {@code @At} whose {@code target} is {@code replaced} names {@code replacement}. Every other part of
 * the class is copied as it is; another {@code @At} of the same injector stays, and Mixin counts the injector's {@code
 * require} over all its points.
 *
 * <p>Thread: stateless.
 */
final class ForeignMixinStandIns {

    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final String UNIQUE = "Lorg/spongepowered/asm/mixin/Unique;";
    private static final String MIXIN_PACKAGE = "Lorg/spongepowered/asm/mixin/";
    private static final String MIXIN_EXTRAS_PACKAGE = "Lcom/llamalad7/mixinextras/";

    private ForeignMixinStandIns() {}

    /** {@code mixinClass} moved by the first of {@code rules} that moves it, or {@code mixinClass} itself. */
    static byte[] apply(
            byte[] mixinClass,
            ClassModel mixin,
            List<ForeignMixinRetarget> rules,
            Function<String, Optional<ClassModel>> patchedClass) {
        for (ForeignMixinRetarget rule : rules) {
            if (rule.kind() != ForeignMixinRetarget.Kind.STAND_IN) {
                continue;
            }
            Optional<String> descriptor = selectorsFit(mixin, rule);
            Optional<Boolean> handlersStatic = handlersStatic(mixin);
            Optional<ForeignMixinRetargets.Call> replaced = ForeignMixinRetargets.Call.parse(rule.replaced());
            Optional<ForeignMixinRetargets.Call> replacement = ForeignMixinRetargets.Call.parse(rule.replacement());
            if (descriptor.isEmpty()
                    || handlersStatic.isEmpty()
                    || replaced.isEmpty()
                    || replacement.isEmpty()
                    || !onlyTarget(mixin, rule.targetClass())
                    || !standInFits(
                            rule,
                            descriptor.get(),
                            handlersStatic.get(),
                            replaced.get(),
                            replacement.get(),
                            patchedClass)) {
                continue;
            }
            return moved(mixin, rule, replacement.get().owner());
        }
        return mixinClass;
    }

    /**
     * The descriptor the selectors of {@code mixin}'s injectors give ({@code ""} when none does), when every Mixin
     * annotation of its members is {@code @Unique} or an injector into {@code rule.method()}; empty otherwise, or when
     * the selectors give two descriptors or none of them is an injector.
     */
    private static Optional<String> selectorsFit(ClassModel mixin, ForeignMixinRetarget rule) {
        String descriptor = "";
        boolean injector = false;
        for (FieldModel field : mixin.fields()) {
            if (annotations(field.attributes()).stream().anyMatch(a -> mixinAnnotation(a) && !unique(a))) {
                return Optional.empty();
            }
        }
        for (MethodModel method : mixin.methods()) {
            for (Annotation annotation : annotations(method.attributes())) {
                if (!mixinAnnotation(annotation) || unique(annotation)) {
                    continue;
                }
                Optional<AnnotationValue> selectors = ForeignMixinRetargets.element(annotation, "method");
                if (selectors.isEmpty()
                        || ForeignMixinRetargets.element(annotation, "target").isPresent()) {
                    return Optional.empty();
                }
                for (AnnotationValue value : ForeignMixinRetargets.values(selectors.get())) {
                    if (!(value instanceof AnnotationValue.OfString text)) {
                        return Optional.empty();
                    }
                    Optional<ForeignMixinRetargets.Call> selector =
                            ForeignMixinRetargets.Call.selector(text.stringValue());
                    if (selector.isEmpty()
                            || !selector.get().name().equals(rule.method())
                            || (selector.get().owner() != null
                                    && !selector.get().owner().equals(rule.targetClass()))) {
                        return Optional.empty();
                    }
                    String given = selector.get().descriptor();
                    if (given != null) {
                        if (!descriptor.isEmpty() && !descriptor.equals(given)) {
                            return Optional.empty();
                        }
                        descriptor = given;
                    }
                }
                injector = true;
            }
        }
        return injector ? Optional.of(descriptor) : Optional.empty();
    }

    /**
     * Whether the handlers of {@code mixin}'s injectors are {@code static}, when they all are or none is; empty when they
     * differ. Mixin requires a handler to be {@code static} exactly when its target method is (ADR-0051 140).
     */
    private static Optional<Boolean> handlersStatic(ClassModel mixin) {
        Boolean found = null;
        for (MethodModel method : mixin.methods()) {
            boolean injector = annotations(method.attributes()).stream()
                    .anyMatch(annotation -> mixinAnnotation(annotation) && !unique(annotation));
            if (!injector) {
                continue;
            }
            boolean isStatic = method.flags().has(AccessFlag.STATIC);
            if (found != null && found != isStatic) {
                return Optional.empty();
            }
            found = isStatic;
        }
        return Optional.ofNullable(found);
    }

    /** Whether {@code mixin} extends {@code Object}, implements nothing and its {@code @Mixin} names only {@code target}. */
    private static boolean onlyTarget(ClassModel mixin, String target) {
        if (!mixin.superclass()
                        .map(type -> type.asInternalName().equals("java/lang/Object"))
                        .orElse(false)
                || !mixin.interfaces().isEmpty()) {
            return false;
        }
        List<String> named = new ArrayList<>();
        for (Annotation annotation : annotations(mixin.attributes())) {
            if (!annotation.className().equalsString(MIXIN)) {
                continue;
            }
            for (AnnotationElement element : annotation.elements()) {
                String name = element.name().stringValue();
                if (name.equals("value")) {
                    for (AnnotationValue value : ForeignMixinRetargets.values(element.value())) {
                        if (!(value instanceof AnnotationValue.OfClass type)) {
                            return false;
                        }
                        named.add(internalName(type.className().stringValue()));
                    }
                } else if (name.equals("targets")) {
                    for (AnnotationValue value : ForeignMixinRetargets.values(element.value())) {
                        if (!(value instanceof AnnotationValue.OfString text)) {
                            return false;
                        }
                        named.add(text.stringValue().replace('.', '/'));
                    }
                }
            }
        }
        return named.equals(List.of(target));
    }

    /**
     * Whether the stand-in has exactly one method named {@code rule.method()} (with {@code descriptor}, when not empty),
     * which is {@code static} exactly when the mixin's handlers are ({@code handlersStatic}), calls {@code replacement}
     * exactly once and never {@code replaced}.
     */
    private static boolean standInFits(
            ForeignMixinRetarget rule,
            String descriptor,
            boolean handlersStatic,
            ForeignMixinRetargets.Call replaced,
            ForeignMixinRetargets.Call replacement,
            Function<String, Optional<ClassModel>> patchedClass) {
        Optional<ClassModel> standIn = patchedClass.apply(replacement.owner());
        if (standIn.isEmpty() || replacement.owner().equals(rule.targetClass())) {
            return false;
        }
        List<MethodModel> methods = standIn.get().methods().stream()
                .filter(method -> method.methodName().equalsString(rule.method())
                        && (descriptor.isEmpty() || method.methodType().equalsString(descriptor)))
                .toList();
        if (methods.size() != 1 || methods.getFirst().flags().has(AccessFlag.STATIC) != handlersStatic) {
            return false;
        }
        List<java.lang.classfile.instruction.InvokeInstruction> calls =
                ForeignMixinRetargets.invokes(methods.getFirst());
        return calls.stream().filter(replacement::matches).count() == 1
                && calls.stream().noneMatch(replaced::matches);
    }

    /** {@code mixin} with its target, its selectors' owner and its {@code @At} targets moved to {@code standIn}. */
    private static byte[] moved(ClassModel mixin, ForeignMixinRetarget rule, String standIn) {
        return ClassFile.of().transformClass(mixin, (type, element) -> {
            if (element instanceof RuntimeInvisibleAnnotationsAttribute invisible) {
                type.with(RuntimeInvisibleAnnotationsAttribute.of(
                        movedTargets(invisible.annotations(), rule.targetClass(), standIn)));
            } else if (element instanceof RuntimeVisibleAnnotationsAttribute visible) {
                type.with(RuntimeVisibleAnnotationsAttribute.of(
                        movedTargets(visible.annotations(), rule.targetClass(), standIn)));
            } else if (element instanceof MethodModel method) {
                type.transformMethod(method, (builder, part) -> {
                    if (part instanceof RuntimeVisibleAnnotationsAttribute visible) {
                        builder.with(RuntimeVisibleAnnotationsAttribute.of(movedPoints(visible.annotations(), rule)));
                    } else if (part instanceof RuntimeInvisibleAnnotationsAttribute invisible) {
                        builder.with(
                                RuntimeInvisibleAnnotationsAttribute.of(movedPoints(invisible.annotations(), rule)));
                    } else {
                        builder.with(part);
                    }
                });
            } else {
                type.with(element);
            }
        });
    }

    /** {@code annotations} with {@code @Mixin}'s class or name {@code target} replaced by {@code standIn}. */
    private static List<Annotation> movedTargets(List<Annotation> annotations, String target, String standIn) {
        List<Annotation> result = new ArrayList<>();
        for (Annotation annotation : annotations) {
            if (!annotation.className().equalsString(MIXIN)) {
                result.add(annotation);
                continue;
            }
            List<AnnotationElement> elements = new ArrayList<>();
            for (AnnotationElement element : annotation.elements()) {
                String name = element.name().stringValue();
                if (name.equals("value")) {
                    elements.add(AnnotationElement.of(
                            "value",
                            AnnotationValue.ofArray(AnnotationValue.ofClass(ClassDesc.ofInternalName(standIn)))));
                } else if (name.equals("targets")) {
                    elements.add(AnnotationElement.of(
                            "targets", AnnotationValue.ofArray(AnnotationValue.ofString(standIn.replace('/', '.')))));
                } else {
                    elements.add(element);
                }
            }
            result.add(Annotation.of(annotation.className(), elements));
        }
        return result;
    }

    /** {@code annotations} with the injectors' selector owners and {@code @At} targets moved by {@code rule}. */
    private static List<Annotation> movedPoints(List<Annotation> annotations, ForeignMixinRetarget rule) {
        String standIn = ForeignMixinRetargets.Call.parse(rule.replacement())
                .orElseThrow()
                .owner();
        List<Annotation> result = new ArrayList<>();
        for (Annotation annotation : annotations) {
            result.add(
                    mixinAnnotation(annotation) && !unique(annotation)
                            ? movedInjector(annotation, rule, standIn)
                            : annotation);
        }
        return result;
    }

    private static Annotation movedInjector(Annotation injector, ForeignMixinRetarget rule, String standIn) {
        List<AnnotationElement> elements = new ArrayList<>();
        for (AnnotationElement element : injector.elements()) {
            String name = element.name().stringValue();
            if (name.equals("method")) {
                List<AnnotationValue> selectors = new ArrayList<>();
                for (AnnotationValue value : ForeignMixinRetargets.values(element.value())) {
                    String text = ((AnnotationValue.OfString) value).stringValue();
                    String owner = "L" + rule.targetClass() + ";";
                    selectors.add(
                            text.startsWith(owner)
                                    ? AnnotationValue.ofString("L" + standIn + ";" + text.substring(owner.length()))
                                    : value);
                }
                elements.add(AnnotationElement.of("method", AnnotationValue.ofArray(selectors)));
            } else if (name.equals("at")) {
                elements.add(AnnotationElement.of("at", movedPoint(element.value(), rule)));
            } else {
                elements.add(element);
            }
        }
        return Annotation.of(injector.className(), elements);
    }

    /** {@code at}, one {@code @At} or an array of them, with each {@code target} equal to {@code replaced} moved. */
    private static AnnotationValue movedPoint(AnnotationValue at, ForeignMixinRetarget rule) {
        if (at instanceof AnnotationValue.OfArray array) {
            return AnnotationValue.ofArray(array.values().stream()
                    .map(value -> movedPoint(value, rule))
                    .toList());
        }
        if (!(at instanceof AnnotationValue.OfAnnotation nested)) {
            return at;
        }
        Annotation point = nested.annotation();
        List<AnnotationElement> elements = new ArrayList<>();
        for (AnnotationElement element : point.elements()) {
            elements.add(
                    element.name().equalsString("target")
                                    && ForeignMixinRetargets.isString(element.value(), rule.replaced())
                            ? AnnotationElement.ofString("target", rule.replacement())
                            : element);
        }
        return AnnotationValue.ofAnnotation(Annotation.of(point.className(), elements));
    }

    private static boolean mixinAnnotation(Annotation annotation) {
        String type = annotation.className().stringValue();
        return type.startsWith(MIXIN_PACKAGE) || type.startsWith(MIXIN_EXTRAS_PACKAGE);
    }

    private static boolean unique(Annotation annotation) {
        return annotation.className().equalsString(UNIQUE);
    }

    private static List<Annotation> annotations(List<? extends Attribute<?>> attributes) {
        List<Annotation> annotations = new ArrayList<>();
        for (Attribute<?> attribute : attributes) {
            if (attribute instanceof RuntimeVisibleAnnotationsAttribute visible) {
                annotations.addAll(visible.annotations());
            } else if (attribute instanceof RuntimeInvisibleAnnotationsAttribute invisible) {
                annotations.addAll(invisible.annotations());
            }
        }
        return annotations;
    }

    private static String internalName(String descriptor) {
        return descriptor.startsWith("L") && descriptor.endsWith(";")
                ? descriptor.substring(1, descriptor.length() - 1)
                : descriptor;
    }
}
