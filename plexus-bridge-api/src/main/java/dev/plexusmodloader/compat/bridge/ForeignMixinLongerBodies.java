package dev.plexusmodloader.compat.bridge;

import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassBuilder;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.TypeKind;
import java.lang.classfile.attribute.RuntimeInvisibleParameterAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleParameterAnnotationsAttribute;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.lang.reflect.AccessFlag;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * The {@link ForeignMixinRetarget.Kind#LONGER_BODY} and {@link ForeignMixinRetarget.Kind#ADDED_ARGUMENT} rules (ADR-0051
 * 99 and 116): an injection into a method whose body the host moved into a form with more arguments, or whose only form
 * in the host has more arguments, moves into that form.
 *
 * <p>A {@code LONGER_BODY} rule applies only where the patched class has both forms ({@code replaced} and {@code
 * replacement}, names with descriptors), with the same {@code static}-ness and return type, {@code replacement} takes
 * {@code replaced}'s arguments followed by at least one more, and {@code replaced} calls {@code replacement} once and
 * makes no other call. An {@code ADDED_ARGUMENT} rule applies only where the patched class has {@code replacement} and
 * not {@code replaced}, and the two descriptors have that relation. An {@code @Inject} moves when its one {@code method}
 * selector names {@code replaced} (with or without a descriptor; an owner, if any, is the rule's class), it has no {@code
 * slice} or {@code target}, and it has one {@code @At} of {@code INVOKE} whose call {@code replacement} makes and, for
 * {@code LONGER_BODY}, {@code replaced} does not. Its selector then names {@code replacement} with its descriptor. A
 * handler that takes the method's arguments stays as a plain method, and a new handler takes the host's arguments, then
 * the callback and the handler's parameters after it (with {@code locals}, the captured locals; otherwise only
 * MixinExtras' {@code @Local} and other sugar; with their parameter annotations), and calls it without the extra
 * arguments. The captured locals are not compared here: the host's Mixin, and before it Plexus's check of the Forge mod,
 * compare them at the moved point. Any other handler stays as written, and the host's Mixin reports it.
 */
final class ForeignMixinLongerBodies {

    private static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    private static final String CALLBACKS = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo";
    private static final String SUFFIX = "$plexusLongerBody";

    private ForeignMixinLongerBodies() {}

    /** {@code mixinClass} with the injections the rules move rewritten, or {@code mixinClass} itself when none moves. */
    static byte[] apply(
            byte[] mixinClass, List<ForeignMixinRetarget> rules, Function<String, Optional<ClassModel>> patchedClass) {
        Map<ForeignMixinRetarget, List<String>> bodies = new HashMap<>();
        for (ForeignMixinRetarget rule : rules) {
            if (rule.kind() == ForeignMixinRetarget.Kind.LONGER_BODY) {
                movedCalls(rule, patchedClass).ifPresent(calls -> bodies.put(rule, calls));
            } else if (rule.kind() == ForeignMixinRetarget.Kind.ADDED_ARGUMENT) {
                addedArgumentCalls(rule, patchedClass).ifPresent(calls -> bodies.put(rule, calls));
            }
        }
        if (bodies.isEmpty()) {
            return mixinClass;
        }
        ClassModel mixin = ClassFile.of().parse(mixinClass);
        Map<MethodModel, Moved> moves = new HashMap<>();
        for (MethodModel method : mixin.methods()) {
            for (Map.Entry<ForeignMixinRetarget, List<String>> body : bodies.entrySet()) {
                moved(method, body.getKey(), body.getValue()).ifPresent(move -> moves.put(method, move));
            }
        }
        if (moves.isEmpty()) {
            return mixinClass;
        }
        return ClassFile.of().transformClass(mixin, (type, element) -> {
            if (!(element instanceof MethodModel method) || !moves.containsKey(method)) {
                type.with(element);
                return;
            }
            Moved move = moves.get(method);
            type.transformMethod(method, (builder, part) -> {
                if (!(part instanceof RuntimeVisibleAnnotationsAttribute)) {
                    builder.with(part);
                } else if (move.extra().isEmpty()) {
                    builder.with(RuntimeVisibleAnnotationsAttribute.of(move.annotations()));
                }
            });
            if (!move.extra().isEmpty()) {
                addHandler(type, mixin, method, move);
            }
        });
    }

    /**
     * A handler's annotations as they move.
     *
     * @param extra the host's extra arguments, which a new handler takes before the callback; empty when the handler does
     *     not take the method's arguments and only its selector changes
     * @param arguments how many of the handler's parameters are the method's arguments
     */
    private record Moved(List<Annotation> annotations, List<ClassDesc> extra, int arguments) {}

    /**
     * The calls {@code replacement} makes, when the patched class has the shape the rule describes; empty otherwise.
     * Each call is in Mixin's target notation.
     */
    private static Optional<List<String>> movedCalls(
            ForeignMixinRetarget rule, Function<String, Optional<ClassModel>> patchedClass) {
        Optional<ClassModel> target = patchedClass.apply(rule.targetClass());
        Optional<MethodModel> shorter = target.flatMap(model -> method(model, rule.replaced()));
        Optional<MethodModel> longer = target.flatMap(model -> method(model, rule.replacement()));
        if (shorter.isEmpty() || longer.isEmpty()) {
            return Optional.empty();
        }
        MethodTypeDesc shorterType = shorter.get().methodTypeSymbol();
        MethodTypeDesc longerType = longer.get().methodTypeSymbol();
        boolean shape = shorter.get().flags().has(AccessFlag.STATIC)
                        == longer.get().flags().has(AccessFlag.STATIC)
                && shorterType.returnType().equals(longerType.returnType())
                && longerType.parameterCount() > shorterType.parameterCount()
                && longerType
                        .parameterList()
                        .subList(0, shorterType.parameterCount())
                        .equals(shorterType.parameterList());
        List<InvokeInstruction> delegate = ForeignMixinRetargets.invokes(shorter.get());
        if (!shape
                || delegate.size() != 1
                || !delegate.getFirst().owner().asInternalName().equals(rule.targetClass())
                || !(delegate.getFirst().name().stringValue()
                                + delegate.getFirst().type().stringValue())
                        .equals(rule.replacement())) {
            return Optional.empty();
        }
        return Optional.of(calls(longer.get()));
    }

    /**
     * For an {@link ForeignMixinRetarget.Kind#ADDED_ARGUMENT} rule, the calls {@code replacement} makes, when the patched
     * class has {@code replacement} and not {@code replaced} and {@code replacement}'s descriptor is {@code replaced}'s
     * with more arguments at the end; empty otherwise.
     */
    private static Optional<List<String>> addedArgumentCalls(
            ForeignMixinRetarget rule, Function<String, Optional<ClassModel>> patchedClass) {
        Optional<ClassModel> target = patchedClass.apply(rule.targetClass());
        if (target.isEmpty()
                || method(target.get(), rule.replaced()).isPresent()
                || rule.replaced().indexOf('(') <= 0) {
            return Optional.empty();
        }
        Optional<MethodModel> longer = method(target.get(), rule.replacement());
        if (longer.isEmpty()) {
            return Optional.empty();
        }
        MethodTypeDesc shorterType = MethodTypeDesc.ofDescriptor(
                rule.replaced().substring(rule.replaced().indexOf('(')));
        MethodTypeDesc longerType = longer.get().methodTypeSymbol();
        boolean shape = shorterType.returnType().equals(longerType.returnType())
                && longerType.parameterCount() > shorterType.parameterCount()
                && longerType
                        .parameterList()
                        .subList(0, shorterType.parameterCount())
                        .equals(shorterType.parameterList());
        return shape ? Optional.of(calls(longer.get())) : Optional.empty();
    }

    /** The calls {@code method} makes, in Mixin's target notation. */
    private static List<String> calls(MethodModel method) {
        return ForeignMixinRetargets.invokes(method).stream()
                .map(call -> "L" + call.owner().asInternalName() + ";"
                        + call.name().stringValue() + call.type().stringValue())
                .toList();
    }

    private static Optional<MethodModel> method(ClassModel model, String nameAndDescriptor) {
        return model.methods().stream()
                .filter(method -> (method.methodName().stringValue()
                                + method.methodType().stringValue())
                        .equals(nameAndDescriptor))
                .findFirst();
    }

    private static Optional<Moved> moved(MethodModel method, ForeignMixinRetarget rule, List<String> movedCalls) {
        List<Annotation> annotations = method.findAttribute(Attributes.runtimeVisibleAnnotations())
                .map(RuntimeVisibleAnnotationsAttribute::annotations)
                .orElse(List.of());
        List<Annotation> moved = new ArrayList<>();
        List<ClassDesc> extra = List.of();
        int argumentCount = 0;
        boolean changed = false;
        for (Annotation annotation : annotations) {
            if (!annotation.className().equalsString(INJECT) || !names(annotation, rule, movedCalls)) {
                moved.add(annotation);
                continue;
            }
            MethodTypeDesc shorter = MethodTypeDesc.ofDescriptor(
                    rule.replaced().substring(rule.replaced().indexOf('(')));
            MethodTypeDesc longer = MethodTypeDesc.ofDescriptor(
                    rule.replacement().substring(rule.replacement().indexOf('(')));
            List<ClassDesc> parameters = method.methodTypeSymbol().parameterList();
            int callback = callbackIndex(parameters);
            boolean captures =
                    ForeignMixinRetargets.element(annotation, "locals").isPresent();
            if (callback < 0 || (!captures && !sugarOnly(method, callback + 1))) {
                return Optional.empty();
            }
            if (callback > 0) {
                boolean staticButNotPrivate =
                        method.flags().has(AccessFlag.STATIC) && !method.flags().has(AccessFlag.PRIVATE);
                if (!parameters.subList(0, callback).equals(shorter.parameterList()) || staticButNotPrivate) {
                    return Optional.empty();
                }
                extra = longer.parameterList().subList(shorter.parameterCount(), longer.parameterCount());
                argumentCount = callback;
            }
            moved.add(withSelector(annotation, rule));
            changed = true;
        }
        return changed ? Optional.of(new Moved(moved, extra, argumentCount)) : Optional.empty();
    }

    /** The index of the one callback parameter, or -1 when there is none or more than one. */
    private static int callbackIndex(List<ClassDesc> parameters) {
        int found = -1;
        for (int i = 0; i < parameters.size(); i++) {
            if (parameters.get(i).descriptorString().startsWith(CALLBACKS)) {
                if (found >= 0) {
                    return -1;
                }
                found = i;
            }
        }
        return found;
    }

    /** Whether each parameter from {@code from} on carries a MixinExtras sugar annotation. */
    private static boolean sugarOnly(MethodModel method, int from) {
        int count = method.methodTypeSymbol().parameterCount();
        if (from == count) {
            return true;
        }
        List<List<Annotation>> invisible = method.findAttribute(Attributes.runtimeInvisibleParameterAnnotations())
                .map(RuntimeInvisibleParameterAnnotationsAttribute::parameterAnnotations)
                .orElse(List.of());
        if (invisible.size() != count) {
            return false;
        }
        for (int i = from; i < count; i++) {
            boolean sugar = invisible.get(i).stream()
                    .anyMatch(annotation ->
                            annotation.className().stringValue().startsWith("Lcom/llamalad7/mixinextras/sugar/"));
            if (!sugar) {
                return false;
            }
        }
        return true;
    }

    private static boolean names(Annotation injector, ForeignMixinRetarget rule, List<String> movedCalls) {
        if (ForeignMixinRetargets.element(injector, "slice").isPresent()
                || ForeignMixinRetargets.element(injector, "target").isPresent()) {
            return false;
        }
        String name = rule.replaced().substring(0, rule.replaced().indexOf('('));
        boolean selector = ForeignMixinRetargets.soleSelector(injector)
                .filter(call -> call.owner() == null || call.owner().equals(rule.targetClass()))
                .filter(call -> call.name().equals(name)
                        && (call.descriptor() == null || rule.replaced().equals(name + call.descriptor())))
                .isPresent();
        List<AnnotationValue> points = ForeignMixinRetargets.element(injector, "at")
                .map(ForeignMixinRetargets::values)
                .orElse(List.of());
        if (!selector || points.size() != 1 || !(points.getFirst() instanceof AnnotationValue.OfAnnotation nested)) {
            return false;
        }
        Annotation at = nested.annotation();
        return ForeignMixinRetargets.element(at, "value")
                        .filter(value -> ForeignMixinRetargets.isString(value, "INVOKE"))
                        .isPresent()
                && ForeignMixinRetargets.element(at, "target")
                        .filter(value -> value instanceof AnnotationValue.OfString call
                                && movedCalls.contains(call.stringValue()))
                        .isPresent();
    }

    private static Annotation withSelector(Annotation injector, ForeignMixinRetarget rule) {
        List<AnnotationElement> elements = new ArrayList<>();
        for (AnnotationElement element : injector.elements()) {
            if (element.name().equalsString("method")) {
                AnnotationValue selector = AnnotationValue.ofString(rule.replacement());
                elements.add(AnnotationElement.of(
                        "method",
                        element.value() instanceof AnnotationValue.OfArray
                                ? AnnotationValue.ofArray(selector)
                                : selector));
            } else {
                elements.add(element);
            }
        }
        return Annotation.of(injector.className(), elements);
    }

    /**
     * Adds the handler with the host's arguments, which calls {@code method} without the extra ones. Parameter
     * annotations move with their parameters.
     */
    private static void addHandler(ClassBuilder type, ClassModel mixin, MethodModel method, Moved move) {
        MethodTypeDesc original = method.methodTypeSymbol();
        List<ClassDesc> parameters = new ArrayList<>(original.parameterList());
        parameters.addAll(move.arguments(), move.extra());
        MethodTypeDesc descriptor = MethodTypeDesc.of(original.returnType(), parameters);
        boolean isStatic = method.flags().has(AccessFlag.STATIC);
        int flags = ClassFile.ACC_PRIVATE | (isStatic ? ClassFile.ACC_STATIC : 0);
        ClassDesc owner = mixin.thisClass().asSymbol();
        String name = method.methodName().stringValue();
        type.withMethod(name + SUFFIX, descriptor, flags, builder -> {
            builder.with(RuntimeVisibleAnnotationsAttribute.of(move.annotations()));
            method.findAttribute(Attributes.runtimeInvisibleParameterAnnotations())
                    .ifPresent(attribute -> builder.with(RuntimeInvisibleParameterAnnotationsAttribute.of(
                            shifted(attribute.parameterAnnotations(), move))));
            method.findAttribute(Attributes.runtimeVisibleParameterAnnotations())
                    .ifPresent(attribute -> builder.with(RuntimeVisibleParameterAnnotationsAttribute.of(
                            shifted(attribute.parameterAnnotations(), move))));
            builder.withCode(code -> {
                if (!isStatic) {
                    code.aload(0);
                }
                for (int i = 0; i < descriptor.parameterCount(); i++) {
                    boolean extra = i >= move.arguments()
                            && i < move.arguments() + move.extra().size();
                    if (!extra) {
                        code.loadLocal(TypeKind.from(descriptor.parameterType(i)), code.parameterSlot(i));
                    }
                }
                // An interface mixin's own methods are interface methods (SpriteResourceLoaderMixin's).
                boolean isInterface = mixin.flags().has(AccessFlag.INTERFACE);
                if (isStatic) {
                    code.invokestatic(owner, name, original, isInterface);
                } else if (isInterface) {
                    code.invokeinterface(owner, name, original);
                } else {
                    code.invokevirtual(owner, name, original);
                }
                code.return_(TypeKind.from(original.returnType()));
            });
        });
    }

    /** {@code annotations} of the original parameters, with none for the extra arguments put in. */
    private static List<List<Annotation>> shifted(List<List<Annotation>> annotations, Moved move) {
        List<List<Annotation>> result = new ArrayList<>(annotations);
        for (int i = 0; i < move.extra().size(); i++) {
            result.add(move.arguments(), List.of());
        }
        return result;
    }
}
