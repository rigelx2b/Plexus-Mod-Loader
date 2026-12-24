package dev.plexusmodloader.compat.bridge;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.Attribute;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.Instruction;
import java.lang.classfile.MethodModel;
import java.lang.classfile.attribute.CodeAttribute;
import java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.lang.reflect.AccessFlag;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Rewrites another loader's mixin class for a host whose patch moved a call that the mixin injects at ({@link
 * ForeignMixinRetarget}, ADR-0051 67, 73 and 82). Only the {@code target} string of a matching {@code @At}, or the {@code
 * method} selector of a matching injector, changes; the rest of the class is copied as it is. A {@link
 * ForeignMixinRetarget.Kind#DROPPED_FLAG} rule may add a handler too ({@link ForeignMixinDroppedFlags}), and so may a
 * {@link ForeignMixinRetarget.Kind#DROPPED_ARGUMENT} rule, which also moves a {@code @Shadow} ({@link
 * ForeignMixinDroppedArguments}), a
 * {@link ForeignMixinRetarget.Kind#CONVERTED_LIST} rule ({@link ForeignMixinConvertedLists}) and a {@link
 * ForeignMixinRetarget.Kind#LONGER_BODY} or {@link ForeignMixinRetarget.Kind#ADDED_ARGUMENT} rule ({@link
 * ForeignMixinLongerBodies}); a {@link
 * ForeignMixinRetarget.Kind#MISSING_FIELD} rule rewrites a field's reads ({@link ForeignMixinMissingFields}). A {@link
 * ForeignMixinRetarget.Kind#STAND_IN} rule moves the whole mixin to the host's stand-in class ({@link
 * ForeignMixinStandIns}); the other rules then do not apply to it.
 *
 * <p>{@link ForeignMixinRetarget.Kind#AFTER_CALL}: an {@code @Inject} (visible or invisible annotation of a method)
 * moves when the class's {@code @Mixin} ({@code value}
 * or {@code targets}) names the rule's {@code targetClass}; its {@code method} is one selector naming the rule's method,
 * with or without a descriptor (and owner); it has no {@code slice} and no {@code target}; and it has exactly one {@code
 * @At}, with {@code value = "INVOKE"}, {@code target} equal to the rule's {@code replaced} and {@code shift = AFTER}, and no
 * other element but {@code remap}. Before it moves, the patched {@code targetClass} is read: each method the selector names
 * calls {@code replacement} exactly once and never calls {@code replaced}, and {@code replacement}, declared in {@code
 * targetClass}, makes {@code replaced} as its last call, right before a return. Otherwise the injection stays as written,
 * and the host's Mixin reports it as it would without the rule. Early returns in {@code replacement} before that call are
 * not looked at.
 *
 * <p>{@link ForeignMixinRetarget.Kind#LONGER_CALL}: an {@code @Inject} moves under the same conditions as for {@link
 * ForeignMixinRetarget.Kind#AFTER_CALL}, but the patched {@code targetClass} is read for another shape: each method the
 * selector names, other than a bridge method, calls {@code replacement} exactly once and never calls {@code replaced},
 * and {@code replacement} has {@code replaced}'s owner and return type and takes {@code replaced}'s arguments followed by at least one more. That
 * {@code replacement} does {@code replaced}'s work is the rule's claim, checked with {@code javap} when it was written.
 * A {@code @ModifyArg} moves for the same shape when its {@code @At} has no {@code shift}, its {@code index} names one of
 * {@code replaced}'s arguments, and its handler takes and returns that argument's type and has no other parameter than
 * MixinExtras sugar: the argument has the same place in both calls. Without an {@code index} Mixin looks for the only
 * argument of that type, and a handler of all arguments would lack the added ones, so neither moves.
 *
 * <p>{@link ForeignMixinRetarget.Kind#MOVED_BODY}: an {@code @Inject}, {@code @ModifyArg}, {@code @ModifyArgs}, {@code
 * @Redirect}, or MixinExtras {@code @WrapOperation}, {@code @ModifyExpressionValue}, {@code @ModifyReceiver} or {@code
 * @WrapWithCondition} moves when the class's {@code @Mixin} names the rule's {@code targetClass}; its {@code method} is one
 * selector naming the rule's method, with or without a descriptor (and owner); it has no {@code slice}, no {@code
 * target} and no {@code locals}; and it has exactly one {@code @At}, with {@code value = "INVOKE"}, {@code target} equal
 * to the rule's {@code replaced}, and no other element but {@code ordinal}, {@code shift}, {@code by} and {@code remap}.
 * Before it moves, the patched {@code targetClass} is read: it has exactly one method the selector names, which never
 * calls {@code replaced} and calls the rule's {@code replacement} exactly once; {@code replacement} has that method's
 * descriptor and {@code static}-ness and calls {@code replaced} more times than the {@code ordinal}. Then the selector
 * names {@code replacement} (with its descriptor when the selector had one). Otherwise the injection stays as written.
 *
 * <p>{@link ForeignMixinRetarget.Kind#SAME_VALUE}: an {@code @Inject} or {@code @ModifyVariable} moves when the class's
 * {@code @Mixin} names the rule's {@code targetClass}; its {@code method} is one selector naming the rule's method; it
 * has no {@code slice}, no {@code target} and no {@code locals}; and it has exactly one {@code @At}, with {@code value =
 * "INVOKE_ASSIGN"}, {@code target} equal to the rule's {@code replaced}, and no other element but {@code remap}. Before
 * it moves, the patched {@code targetClass} is read: each method the selector names calls {@code replacement} exactly
 * once and never calls {@code replaced}, and both return the same type.
 *
 * <p>{@link ForeignMixinRetarget.Kind#SWAPPED_CALL}: an {@code @Inject} moves when the class's {@code @Mixin} names the
 * rule's {@code targetClass}; its {@code method} is one selector naming the rule's method; it has no {@code slice} and
 * no {@code target}; and it has exactly one {@code @At}, with {@code value = "INVOKE"}, {@code target} equal to the
 * rule's {@code replaced}, {@code shift} {@code BEFORE}, {@code NONE} or none, and no other element but {@code remap}.
 * Its {@code locals} may capture: the host's Mixin, and before it Plexus's check of the Forge mod, compare the locals at
 * the moved point. Before it moves, the patched {@code targetClass} is read: each method the selector names calls {@code
 * replacement} exactly once and never calls {@code replaced}, and both calls take the same arguments.
 *
 * <p>{@link ForeignMixinRetarget.Kind#RENAMED_FIELD}: an {@code @Accessor} (visible or invisible annotation of a
 * method) whose {@code value} is the rule's field name names the rule's {@code replacement} instead, when the class's
 * {@code @Mixin} names the rule's {@code targetClass} and the patched {@code targetClass} has no field of the old name
 * and a field named {@code replacement} of the rule's descriptor. An accessor without a {@code value} stays as written.
 *
 * <p>Thread: stateless.
 */
@ApiStability(StabilityLevel.INTERNAL)
public final class ForeignMixinRetargets {

    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    private static final String MODIFY_ARG = "Lorg/spongepowered/asm/mixin/injection/ModifyArg;";
    private static final String ACCESSOR = "Lorg/spongepowered/asm/mixin/gen/Accessor;";
    private static final Set<String> AT_ELEMENTS = Set.of("value", "target", "shift", "remap");
    /** The {@code @At} elements a {@code @ModifyArg} that a {@link ForeignMixinRetarget.Kind#LONGER_CALL} rule moves has. */
    private static final Set<String> ARGUMENT_AT_ELEMENTS = Set.of("value", "target", "remap");
    /** The injectors a {@link ForeignMixinRetarget.Kind#MOVED_BODY} rule moves. */
    private static final Set<String> MOVED_BODY_INJECTORS = Set.of(
            INJECT,
            MODIFY_ARG,
            "Lorg/spongepowered/asm/mixin/injection/ModifyArgs;",
            "Lorg/spongepowered/asm/mixin/injection/Redirect;",
            "Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;",
            "Lcom/llamalad7/mixinextras/injector/ModifyExpressionValue;",
            "Lcom/llamalad7/mixinextras/injector/ModifyReceiver;",
            "Lcom/llamalad7/mixinextras/injector/WrapWithCondition;");
    /** The {@code @At} elements a {@link ForeignMixinRetarget.Kind#MOVED_BODY} rule allows. */
    private static final Set<String> MOVED_BODY_AT_ELEMENTS =
            Set.of("value", "target", "ordinal", "shift", "by", "remap");

    /** The injectors a {@link ForeignMixinRetarget.Kind#SAME_VALUE} rule moves. */
    private static final Set<String> SAME_VALUE_INJECTORS =
            Set.of(INJECT, "Lorg/spongepowered/asm/mixin/injection/ModifyVariable;");

    private ForeignMixinRetargets() {}

    /**
     * {@code mixinClass} with each {@code @Inject} that one of {@code rules} moves rewritten, or {@code mixinClass} itself
     * (the same array) when none moves.
     *
     * @param mixinClass the class file of a mixin class, as its mod's jar has it
     * @param rules the host's rules ({@link GameHost#foreignMixinRetargets()})
     * @param gameClasses the class file of an internal name in the host's patched game, when it has the class
     * @throws IllegalArgumentException when {@code mixinClass} or a game class is not a class file
     */
    public static byte[] apply(
            byte[] mixinClass, List<ForeignMixinRetarget> rules, Function<String, Optional<byte[]>> gameClasses) {
        if (rules.isEmpty()) {
            return mixinClass;
        }
        ClassModel mixin = ClassFile.of().parse(mixinClass);
        List<String> targets = mixinTargets(mixin);
        List<ForeignMixinRetarget> candidates = rules.stream()
                .filter(rule -> targets.contains(rule.targetClass()))
                .toList();
        if (candidates.isEmpty()) {
            return mixinClass;
        }
        Map<String, ClassModel> patched = new HashMap<>();
        Function<String, Optional<ClassModel>> patchedClass = name -> Optional.ofNullable(patched.computeIfAbsent(
                name, key -> gameClasses.apply(key).map(ClassFile.of()::parse).orElse(null)));
        // A mixin moved to a stand-in no longer targets the class the other rules are about.
        byte[] standIn = ForeignMixinStandIns.apply(mixinClass, mixin, candidates, patchedClass);
        if (standIn != mixinClass) {
            return standIn;
        }
        byte[] moved = moveInjections(mixinClass, mixin, candidates, patchedClass);
        byte[] flags = ForeignMixinDroppedFlags.apply(moved, candidates, patchedClass);
        byte[] arguments = ForeignMixinDroppedArguments.apply(flags, candidates, patchedClass);
        byte[] bodies = ForeignMixinLongerBodies.apply(arguments, candidates, patchedClass);
        byte[] fields = ForeignMixinMissingFields.apply(bodies, candidates, patchedClass);
        byte[] lists = ForeignMixinConvertedLists.apply(fields, candidates, patchedClass);
        return ForeignMixinCallSites.apply(lists, candidates, patchedClass);
    }

    /** {@code mixinClass} with the annotations that the rules other than the dropped flags move rewritten. */
    private static byte[] moveInjections(
            byte[] mixinClass,
            ClassModel mixin,
            List<ForeignMixinRetarget> candidates,
            Function<String, Optional<ClassModel>> patchedClass) {
        // The rewritten annotations attributes by method (name and descriptor).
        Map<String, List<Attribute<?>>> rewritten = new HashMap<>();
        for (MethodModel method : mixin.methods()) {
            boolean changed = false;
            List<Attribute<?>> attributes = new ArrayList<>();
            for (Attribute<?> attribute : method.attributes()) {
                if (attribute instanceof RuntimeVisibleAnnotationsAttribute visible) {
                    List<Annotation> read = visible.annotations();
                    List<Annotation> annotations = rewrite(method, read, candidates, patchedClass);
                    changed |= annotations != read;
                    attributes.add(RuntimeVisibleAnnotationsAttribute.of(annotations));
                } else if (attribute instanceof RuntimeInvisibleAnnotationsAttribute invisible) {
                    List<Annotation> read = invisible.annotations();
                    List<Annotation> annotations = rewrite(method, read, candidates, patchedClass);
                    changed |= annotations != read;
                    attributes.add(RuntimeInvisibleAnnotationsAttribute.of(annotations));
                }
            }
            if (changed) {
                rewritten.put(key(method), attributes);
            }
        }
        if (rewritten.isEmpty()) {
            return mixinClass;
        }
        return ClassFile.of().transformClass(mixin, (type, element) -> {
            if (element instanceof MethodModel method && rewritten.containsKey(key(method))) {
                List<Attribute<?>> attributes = rewritten.get(key(method));
                type.transformMethod(method, (builder, part) -> {
                    if (part instanceof RuntimeVisibleAnnotationsAttribute) {
                        attributes.stream()
                                .filter(RuntimeVisibleAnnotationsAttribute.class::isInstance)
                                .forEach(attribute -> builder.with((RuntimeVisibleAnnotationsAttribute) attribute));
                    } else if (part instanceof RuntimeInvisibleAnnotationsAttribute) {
                        attributes.stream()
                                .filter(RuntimeInvisibleAnnotationsAttribute.class::isInstance)
                                .forEach(attribute -> builder.with((RuntimeInvisibleAnnotationsAttribute) attribute));
                    } else {
                        builder.with(part);
                    }
                });
            } else {
                type.with(element);
            }
        });
    }

    /** {@code annotations} of {@code handler} with each injector a rule moves rewritten; the same list when none moves. */
    private static List<Annotation> rewrite(
            MethodModel handler,
            List<Annotation> annotations,
            List<ForeignMixinRetarget> rules,
            Function<String, Optional<ClassModel>> patchedClass) {
        List<Annotation> result = new ArrayList<>(annotations.size());
        boolean changed = false;
        for (Annotation annotation : annotations) {
            Annotation moved = annotation;
            String type = annotation.className().stringValue();
            for (ForeignMixinRetarget rule : rules) {
                Optional<Annotation> retargeted = switch (rule.kind()) {
                    case AFTER_CALL ->
                        type.equals(INJECT) ? retarget(annotation, rule, patchedClass) : Optional.empty();
                    case LONGER_CALL ->
                        switch (type) {
                            case INJECT -> retarget(annotation, rule, patchedClass);
                            case MODIFY_ARG -> longerCallArgument(handler, annotation, rule, patchedClass);
                            default -> Optional.empty();
                        };
                    case MOVED_BODY ->
                        MOVED_BODY_INJECTORS.contains(type)
                                ? movedBody(annotation, rule, patchedClass)
                                : Optional.empty();
                    case SAME_VALUE ->
                        SAME_VALUE_INJECTORS.contains(type)
                                ? sameValue(annotation, rule, patchedClass)
                                : Optional.empty();
                    case SWAPPED_CALL ->
                        type.equals(INJECT) ? swappedCall(annotation, rule, patchedClass) : Optional.empty();
                    case RENAMED_FIELD ->
                        type.equals(ACCESSOR) ? renamedField(annotation, rule, patchedClass) : Optional.empty();
                    case DROPPED_FLAG,
                            DROPPED_ARGUMENT,
                            LONGER_BODY,
                            ADDED_ARGUMENT,
                            LOCAL_TO_ARGUMENT,
                            MISSING_FIELD,
                            CONVERTED_LIST,
                            CALL_SITE,
                            STAND_IN -> Optional.empty();
                };
                if (retargeted.isPresent()) {
                    moved = retargeted.get();
                    break;
                }
            }
            changed |= moved != annotation;
            result.add(moved);
        }
        return changed ? List.copyOf(result) : annotations;
    }

    /** The {@code @Inject} with its {@code @At} target moved by {@code rule}, or empty when the rule does not move it. */
    private static Optional<Annotation> retarget(
            Annotation inject, ForeignMixinRetarget rule, Function<String, Optional<ClassModel>> patchedClass) {
        if (element(inject, "slice").isPresent() || element(inject, "target").isPresent()) {
            return Optional.empty();
        }
        List<AnnotationValue> methods =
                element(inject, "method").map(ForeignMixinRetargets::values).orElse(List.of());
        if (methods.size() != 1 || !(methods.getFirst() instanceof AnnotationValue.OfString selector)) {
            return Optional.empty();
        }
        Optional<Call> named = Call.selector(selector.stringValue());
        if (named.isEmpty() || !named.get().name().equals(rule.method())) {
            return Optional.empty();
        }
        Optional<AnnotationValue> atValue = element(inject, "at");
        List<AnnotationValue> points =
                atValue.map(ForeignMixinRetargets::values).orElse(List.of());
        if (points.size() != 1 || !(points.getFirst() instanceof AnnotationValue.OfAnnotation nested)) {
            return Optional.empty();
        }
        Annotation at = nested.annotation();
        boolean fits = at.elements().stream()
                        .allMatch(e -> AT_ELEMENTS.contains(e.name().stringValue()))
                && element(at, "value").filter(v -> isString(v, "INVOKE")).isPresent()
                && element(at, "target")
                        .filter(v -> isString(v, rule.replaced()))
                        .isPresent()
                && element(at, "shift")
                        .filter(v -> v instanceof AnnotationValue.OfEnum shift
                                && shift.constantName().equalsString("AFTER"))
                        .isPresent();
        boolean shape = rule.kind() == ForeignMixinRetarget.Kind.LONGER_CALL
                ? longerCallShape(rule, named.get().descriptor(), patchedClass)
                : patchedShape(rule, named.get().descriptor(), patchedClass);
        if (!fits || !shape) {
            return Optional.empty();
        }
        return Optional.of(withAtTarget(inject, at, atValue.get(), rule.replacement()));
    }

    /**
     * The {@code @ModifyArg} of {@code handler} with its {@code @At} target moved by a {@link
     * ForeignMixinRetarget.Kind#LONGER_CALL} {@code rule}, or empty when the rule does not move it.
     */
    private static Optional<Annotation> longerCallArgument(
            MethodModel handler,
            Annotation modifyArg,
            ForeignMixinRetarget rule,
            Function<String, Optional<ClassModel>> patchedClass) {
        if (element(modifyArg, "slice").isPresent()
                || element(modifyArg, "target").isPresent()) {
            return Optional.empty();
        }
        Optional<Call> named = soleSelector(modifyArg)
                .filter(call -> call.name().equals(rule.method())
                        && (call.owner() == null || call.owner().equals(rule.targetClass())));
        Optional<AnnotationValue> atValue = element(modifyArg, "at");
        List<AnnotationValue> points =
                atValue.map(ForeignMixinRetargets::values).orElse(List.of());
        if (named.isEmpty()
                || points.size() != 1
                || !(points.getFirst() instanceof AnnotationValue.OfAnnotation nested)) {
            return Optional.empty();
        }
        Annotation at = nested.annotation();
        boolean fits = at.elements().stream()
                        .allMatch(e -> ARGUMENT_AT_ELEMENTS.contains(e.name().stringValue()))
                && element(at, "value").filter(v -> isString(v, "INVOKE")).isPresent()
                && element(at, "target")
                        .filter(v -> isString(v, rule.replaced()))
                        .isPresent();
        if (!fits
                || !takesSharedArgument(handler, modifyArg, rule)
                || !longerCallShape(rule, named.get().descriptor(), patchedClass)) {
            return Optional.empty();
        }
        return Optional.of(withAtTarget(modifyArg, at, atValue.get(), rule.replacement()));
    }

    /**
     * Whether the {@code index} of {@code modifyArg} names an argument of the rule's {@code replaced}, and {@code handler}
     * takes that argument alone (and MixinExtras sugar) and returns its type.
     */
    private static boolean takesSharedArgument(MethodModel handler, Annotation modifyArg, ForeignMixinRetarget rule) {
        Optional<Call> replaced = Call.parse(rule.replaced());
        if (replaced.isEmpty() || !(element(modifyArg, "index").orElse(null) instanceof AnnotationValue.OfInt index)) {
            return false;
        }
        List<ClassDesc> arguments =
                MethodTypeDesc.ofDescriptor(replaced.get().descriptor()).parameterList();
        MethodTypeDesc type = handler.methodTypeSymbol();
        int place = index.intValue();
        return place >= 0
                && place < arguments.size()
                && type.parameterCount() > 0
                && type.parameterType(0).equals(arguments.get(place))
                && type.returnType().equals(arguments.get(place))
                && ForeignMixinLongerBodies.sugarOnly(handler, 1);
    }

    /**
     * The {@code @Accessor} naming the host's field by a {@link ForeignMixinRetarget.Kind#RENAMED_FIELD} {@code rule}, or
     * empty when the rule does not rename it.
     */
    private static Optional<Annotation> renamedField(
            Annotation accessor, ForeignMixinRetarget rule, Function<String, Optional<ClassModel>> patchedClass) {
        if (!element(accessor, "value")
                .filter(value -> isString(value, rule.method()))
                .isPresent()) {
            return Optional.empty();
        }
        Optional<ClassModel> target = patchedClass.apply(rule.targetClass());
        boolean renamed = target.isPresent()
                && target.get().fields().stream()
                        .noneMatch(field -> field.fieldName().equalsString(rule.method()))
                && target.get().fields().stream()
                        .anyMatch(field -> field.fieldName().equalsString(rule.replacement())
                                && field.fieldType().equalsString(rule.replaced()));
        if (!renamed) {
            return Optional.empty();
        }
        List<AnnotationElement> elements = new ArrayList<>();
        for (AnnotationElement element : accessor.elements()) {
            elements.add(
                    element.name().equalsString("value")
                            ? AnnotationElement.ofString("value", rule.replacement())
                            : element);
        }
        return Optional.of(Annotation.of(accessor.className(), elements));
    }

    /** {@code injector} with the {@code target} of {@code at}, the one point of its {@code at} element, replaced. */
    private static Annotation withAtTarget(Annotation injector, Annotation at, AnnotationValue atValue, String target) {
        List<AnnotationElement> atElements = new ArrayList<>();
        for (AnnotationElement element : at.elements()) {
            atElements.add(
                    element.name().equalsString("target") ? AnnotationElement.ofString("target", target) : element);
        }
        AnnotationValue movedAt = AnnotationValue.ofAnnotation(Annotation.of(at.className(), atElements));
        AnnotationValue newAt = atValue instanceof AnnotationValue.OfArray ? AnnotationValue.ofArray(movedAt) : movedAt;
        List<AnnotationElement> elements = new ArrayList<>();
        for (AnnotationElement element : injector.elements()) {
            elements.add(element.name().equalsString("at") ? AnnotationElement.of("at", newAt) : element);
        }
        return Annotation.of(injector.className(), elements);
    }

    /**
     * The injector with its {@code @At} target moved by a {@link ForeignMixinRetarget.Kind#SAME_VALUE} {@code rule}, or
     * empty when the rule does not move it.
     */
    private static Optional<Annotation> sameValue(
            Annotation injector, ForeignMixinRetarget rule, Function<String, Optional<ClassModel>> patchedClass) {
        if (element(injector, "slice").isPresent()
                || element(injector, "target").isPresent()
                || element(injector, "locals").isPresent()) {
            return Optional.empty();
        }
        Optional<Call> named = soleSelector(injector)
                .filter(call -> call.name().equals(rule.method())
                        && (call.owner() == null || call.owner().equals(rule.targetClass())));
        Optional<AnnotationValue> atValue = element(injector, "at");
        List<AnnotationValue> points =
                atValue.map(ForeignMixinRetargets::values).orElse(List.of());
        if (named.isEmpty()
                || points.size() != 1
                || !(points.getFirst() instanceof AnnotationValue.OfAnnotation nested)) {
            return Optional.empty();
        }
        Annotation at = nested.annotation();
        boolean fits = at.elements().stream()
                        .allMatch(e -> Set.of("value", "target", "remap")
                                .contains(e.name().stringValue()))
                && element(at, "value")
                        .filter(v -> isString(v, "INVOKE_ASSIGN"))
                        .isPresent()
                && element(at, "target")
                        .filter(v -> isString(v, rule.replaced()))
                        .isPresent();
        if (!fits || !sameValueShape(rule, named.get().descriptor(), patchedClass)) {
            return Optional.empty();
        }
        return Optional.of(withAtTarget(injector, at, atValue.get(), rule.replacement()));
    }

    /** Whether the methods the selector names call {@code replacement} once, never {@code replaced}, for one type. */
    private static boolean sameValueShape(
            ForeignMixinRetarget rule, String descriptor, Function<String, Optional<ClassModel>> patchedClass) {
        Optional<Call> replaced = Call.parse(rule.replaced());
        Optional<Call> replacement = Call.parse(rule.replacement());
        Optional<ClassModel> target = patchedClass.apply(rule.targetClass());
        if (replaced.isEmpty()
                || replacement.isEmpty()
                || target.isEmpty()
                || !returnType(replaced.get()).equals(returnType(replacement.get()))) {
            return false;
        }
        List<MethodModel> methods = target.get().methods().stream()
                .filter(method -> method.methodName().equalsString(rule.method())
                        && (descriptor == null || method.methodType().equalsString(descriptor)))
                .toList();
        return !methods.isEmpty()
                && methods.stream()
                        .map(ForeignMixinRetargets::invokes)
                        .allMatch(calls -> calls.stream()
                                                .filter(replacement.get()::matches)
                                                .count()
                                        == 1
                                && calls.stream().noneMatch(replaced.get()::matches));
    }

    /**
     * The {@code @Inject} with its {@code @At} target moved by a {@link ForeignMixinRetarget.Kind#SWAPPED_CALL} {@code
     * rule}, or empty when the rule does not move it.
     */
    private static Optional<Annotation> swappedCall(
            Annotation inject, ForeignMixinRetarget rule, Function<String, Optional<ClassModel>> patchedClass) {
        if (element(inject, "slice").isPresent() || element(inject, "target").isPresent()) {
            return Optional.empty();
        }
        Optional<Call> named = soleSelector(inject)
                .filter(call -> call.name().equals(rule.method())
                        && (call.owner() == null || call.owner().equals(rule.targetClass())));
        Optional<AnnotationValue> atValue = element(inject, "at");
        List<AnnotationValue> points =
                atValue.map(ForeignMixinRetargets::values).orElse(List.of());
        if (named.isEmpty()
                || points.size() != 1
                || !(points.getFirst() instanceof AnnotationValue.OfAnnotation nested)) {
            return Optional.empty();
        }
        Annotation at = nested.annotation();
        // Mixin's default shift, NONE, is the point before the call too.
        boolean fits = at.elements().stream()
                        .allMatch(e -> AT_ELEMENTS.contains(e.name().stringValue()))
                && element(at, "value").filter(v -> isString(v, "INVOKE")).isPresent()
                && element(at, "target")
                        .filter(v -> isString(v, rule.replaced()))
                        .isPresent()
                && element(at, "shift")
                        .map(v -> v instanceof AnnotationValue.OfEnum shift
                                && (shift.constantName().equalsString("BEFORE")
                                        || shift.constantName().equalsString("NONE")))
                        .orElse(true);
        if (!fits || !swappedCallShape(rule, named.get().descriptor(), patchedClass)) {
            return Optional.empty();
        }
        return Optional.of(withAtTarget(inject, at, atValue.get(), rule.replacement()));
    }

    /**
     * Whether, for a {@link ForeignMixinRetarget.Kind#SWAPPED_CALL} {@code rule}, {@code replaced} and {@code
     * replacement} take the same arguments, and the methods the selector names call {@code replacement} exactly once and
     * never {@code replaced}.
     */
    private static boolean swappedCallShape(
            ForeignMixinRetarget rule, String descriptor, Function<String, Optional<ClassModel>> patchedClass) {
        Optional<Call> replaced = Call.parse(rule.replaced());
        Optional<Call> replacement = Call.parse(rule.replacement());
        Optional<ClassModel> target = patchedClass.apply(rule.targetClass());
        if (replaced.isEmpty()
                || replacement.isEmpty()
                || target.isEmpty()
                || !arguments(replaced.get()).equals(arguments(replacement.get()))) {
            return false;
        }
        List<MethodModel> methods = target.get().methods().stream()
                .filter(method -> method.methodName().equalsString(rule.method())
                        && (descriptor == null || method.methodType().equalsString(descriptor)))
                .toList();
        return !methods.isEmpty()
                && methods.stream()
                        .map(ForeignMixinRetargets::invokes)
                        .allMatch(calls -> calls.stream()
                                                .filter(replacement.get()::matches)
                                                .count()
                                        == 1
                                && calls.stream().noneMatch(replaced.get()::matches));
    }

    private static String arguments(Call call) {
        return call.descriptor().substring(0, call.descriptor().indexOf(')') + 1);
    }

    /**
     * Whether, for a {@link ForeignMixinRetarget.Kind#LONGER_CALL} {@code rule}, {@code replacement} is a method of
     * {@code replaced}'s class with its return type and its arguments followed by more, and the methods the selector
     * names (bridge methods aside) call {@code replacement} exactly once and never {@code replaced}.
     */
    private static boolean longerCallShape(
            ForeignMixinRetarget rule, String descriptor, Function<String, Optional<ClassModel>> patchedClass) {
        Optional<Call> replaced = Call.parse(rule.replaced());
        Optional<Call> replacement = Call.parse(rule.replacement());
        if (replaced.isEmpty()
                || replacement.isEmpty()
                || !replaced.get().owner().equals(replacement.get().owner())
                || !returnType(replaced.get()).equals(returnType(replacement.get()))) {
            return false;
        }
        String arguments = replaced.get()
                .descriptor()
                .substring(0, replaced.get().descriptor().indexOf(')'));
        String longer = replacement
                .get()
                .descriptor()
                .substring(0, replacement.get().descriptor().indexOf(')'));
        Optional<ClassModel> target = patchedClass.apply(rule.targetClass());
        if (longer.length() <= arguments.length() || !longer.startsWith(arguments) || target.isEmpty()) {
            return false;
        }
        // A bridge method of that name (RecipeManager's prepare returning Object) only calls the real one.
        List<MethodModel> methods = target.get().methods().stream()
                .filter(method -> method.methodName().equalsString(rule.method())
                        && (descriptor == null || method.methodType().equalsString(descriptor))
                        && (method.flags().flagsMask() & ClassFile.ACC_BRIDGE) == 0)
                .toList();
        return !methods.isEmpty()
                && methods.stream()
                        .map(ForeignMixinRetargets::invokes)
                        .allMatch(calls -> calls.stream()
                                                .filter(replacement.get()::matches)
                                                .count()
                                        == 1
                                && calls.stream().noneMatch(replaced.get()::matches));
    }

    private static String returnType(Call call) {
        return call.descriptor().substring(call.descriptor().indexOf(')') + 1);
    }

    /** The one {@code method} selector of {@code injector}, when it has one and it has no pattern. */
    static Optional<Call> soleSelector(Annotation injector) {
        List<AnnotationValue> methods =
                element(injector, "method").map(ForeignMixinRetargets::values).orElse(List.of());
        return methods.size() == 1 && methods.getFirst() instanceof AnnotationValue.OfString selector
                ? Call.selector(selector.stringValue())
                : Optional.empty();
    }

    /**
     * Whether the patched {@code rule.targetClass()} has the shape the rule describes, for the methods named {@code
     * rule.method()} (with {@code descriptor}, when not null).
     */
    private static boolean patchedShape(
            ForeignMixinRetarget rule, String descriptor, Function<String, Optional<ClassModel>> patchedClass) {
        Optional<Call> replaced = Call.parse(rule.replaced());
        Optional<Call> replacement = Call.parse(rule.replacement());
        Optional<ClassModel> target = patchedClass.apply(rule.targetClass());
        if (replaced.isEmpty()
                || replacement.isEmpty()
                || target.isEmpty()
                || !rule.targetClass().equals(replacement.get().owner())) {
            return false;
        }
        List<MethodModel> methods = target.get().methods().stream()
                .filter(method -> method.methodName().equalsString(rule.method())
                        && (descriptor == null || method.methodType().equalsString(descriptor)))
                .toList();
        if (methods.isEmpty()) {
            return false;
        }
        for (MethodModel method : methods) {
            List<InvokeInstruction> calls = invokes(method);
            if (calls.stream().filter(replacement.get()::matches).count() != 1
                    || calls.stream().anyMatch(replaced.get()::matches)) {
                return false;
            }
        }
        Optional<MethodModel> helper = target.get().methods().stream()
                .filter(method -> method.methodName()
                                .equalsString(replacement.get().name())
                        && method.methodType().equalsString(replacement.get().descriptor()))
                .findFirst();
        if (helper.isEmpty()) {
            return false;
        }
        List<Instruction> code = helper.get()
                .findAttribute(Attributes.code())
                .map(ForeignMixinRetargets::instructions)
                .orElse(List.of());
        for (int i = code.size() - 1; i >= 0; i--) {
            if (code.get(i) instanceof InvokeInstruction last) {
                return replaced.get().matches(last)
                        && i + 1 < code.size()
                        && code.get(i + 1) instanceof ReturnInstruction;
            }
        }
        return false;
    }

    /**
     * The injector with its {@code method} selector moved by a {@link ForeignMixinRetarget.Kind#MOVED_BODY} {@code
     * rule}, or empty when the rule does not move it.
     */
    private static Optional<Annotation> movedBody(
            Annotation injector, ForeignMixinRetarget rule, Function<String, Optional<ClassModel>> patchedClass) {
        if (element(injector, "slice").isPresent()
                || element(injector, "target").isPresent()
                || element(injector, "locals").isPresent()) {
            return Optional.empty();
        }
        Optional<AnnotationValue> methodValue = element(injector, "method");
        List<AnnotationValue> methods =
                methodValue.map(ForeignMixinRetargets::values).orElse(List.of());
        if (methods.size() != 1 || !(methods.getFirst() instanceof AnnotationValue.OfString selector)) {
            return Optional.empty();
        }
        Optional<Call> named = Call.selector(selector.stringValue());
        if (named.isEmpty()
                || !named.get().name().equals(rule.method())
                || (named.get().owner() != null && !named.get().owner().equals(rule.targetClass()))) {
            return Optional.empty();
        }
        List<AnnotationValue> points =
                element(injector, "at").map(ForeignMixinRetargets::values).orElse(List.of());
        if (points.size() != 1 || !(points.getFirst() instanceof AnnotationValue.OfAnnotation nested)) {
            return Optional.empty();
        }
        Annotation at = nested.annotation();
        boolean fits = at.elements().stream()
                        .allMatch(e -> MOVED_BODY_AT_ELEMENTS.contains(e.name().stringValue()))
                && element(at, "value").filter(v -> isString(v, "INVOKE")).isPresent()
                && element(at, "target")
                        .filter(v -> isString(v, rule.replaced()))
                        .isPresent();
        Optional<AnnotationValue> ordinalValue = element(at, "ordinal");
        if (ordinalValue.isPresent() && !(ordinalValue.get() instanceof AnnotationValue.OfInt)) {
            return Optional.empty();
        }
        int ordinal = ordinalValue
                .map(value -> ((AnnotationValue.OfInt) value).intValue())
                .orElse(-1);
        if (!fits || !movedBodyShape(rule, named.get().descriptor(), ordinal, patchedClass)) {
            return Optional.empty();
        }
        Call helper = Call.selector(rule.replacement()).orElseThrow();
        String movedSelector =
                (named.get().owner() == null ? "" : "L" + named.get().owner() + ";")
                        + helper.name()
                        + (named.get().descriptor() == null ? "" : helper.descriptor());
        AnnotationValue movedValue = AnnotationValue.ofString(movedSelector);
        AnnotationValue newMethod =
                methodValue.get() instanceof AnnotationValue.OfArray ? AnnotationValue.ofArray(movedValue) : movedValue;
        List<AnnotationElement> elements = new ArrayList<>();
        for (AnnotationElement element : injector.elements()) {
            elements.add(element.name().equalsString("method") ? AnnotationElement.of("method", newMethod) : element);
        }
        return Optional.of(Annotation.of(injector.className(), elements));
    }

    /**
     * Whether the patched {@code rule.targetClass()} has the shape a {@link ForeignMixinRetarget.Kind#MOVED_BODY} rule
     * describes, for the one method named {@code rule.method()} (with {@code descriptor}, when not null), and its body
     * holds the {@code ordinal}-th call {@code rule.replaced()} (any, when negative).
     */
    private static boolean movedBodyShape(
            ForeignMixinRetarget rule,
            String descriptor,
            int ordinal,
            Function<String, Optional<ClassModel>> patchedClass) {
        Optional<Call> replaced = Call.parse(rule.replaced());
        Optional<Call> helperName = Call.selector(rule.replacement());
        Optional<ClassModel> target = patchedClass.apply(rule.targetClass());
        if (replaced.isEmpty()
                || helperName.isEmpty()
                || helperName.get().owner() != null
                || helperName.get().descriptor() == null
                || target.isEmpty()) {
            return false;
        }
        Call helperCall = new Call(
                rule.targetClass(), helperName.get().name(), helperName.get().descriptor());
        List<MethodModel> methods = target.get().methods().stream()
                .filter(method -> method.methodName().equalsString(rule.method())
                        && (descriptor == null || method.methodType().equalsString(descriptor)))
                .toList();
        Optional<MethodModel> helper = target.get().methods().stream()
                .filter(method -> method.methodName().equalsString(helperCall.name())
                        && method.methodType().equalsString(helperCall.descriptor()))
                .findFirst();
        if (methods.size() != 1 || helper.isEmpty()) {
            return false;
        }
        MethodModel method = methods.getFirst();
        if (!method.methodType().equalsString(helperCall.descriptor())
                || method.flags().has(AccessFlag.STATIC) != helper.get().flags().has(AccessFlag.STATIC)) {
            return false;
        }
        List<InvokeInstruction> calls = invokes(method);
        if (calls.stream().anyMatch(replaced.get()::matches)
                || calls.stream().filter(helperCall::matches).count() != 1) {
            return false;
        }
        long moved =
                invokes(helper.get()).stream().filter(replaced.get()::matches).count();
        return moved > Math.max(ordinal, 0);
    }

    private static List<Instruction> instructions(CodeAttribute code) {
        List<Instruction> instructions = new ArrayList<>();
        code.elementList().forEach(element -> {
            if (element instanceof Instruction instruction) {
                instructions.add(instruction);
            }
        });
        return instructions;
    }

    static List<InvokeInstruction> invokes(MethodModel method) {
        List<InvokeInstruction> calls = new ArrayList<>();
        method.findAttribute(Attributes.code())
                .ifPresent(code -> code.elementList().forEach(element -> {
                    if (element instanceof InvokeInstruction invoke) {
                        calls.add(invoke);
                    }
                }));
        return calls;
    }

    /** The internal names of {@code @Mixin}'s {@code value} classes and {@code targets} strings. */
    private static List<String> mixinTargets(ClassModel mixin) {
        List<String> targets = new ArrayList<>();
        for (Attribute<?> attribute : mixin.attributes()) {
            List<Annotation> annotations = attribute instanceof RuntimeInvisibleAnnotationsAttribute invisible
                    ? invisible.annotations()
                    : attribute instanceof RuntimeVisibleAnnotationsAttribute visible
                            ? visible.annotations()
                            : List.of();
            for (Annotation annotation : annotations) {
                if (!annotation.className().equalsString(MIXIN)) {
                    continue;
                }
                element(annotation, "value")
                        .map(ForeignMixinRetargets::values)
                        .orElse(List.of())
                        .forEach(value -> {
                            if (value instanceof AnnotationValue.OfClass type) {
                                String descriptor = ClassDesc.ofDescriptor(
                                                type.className().stringValue())
                                        .descriptorString();
                                if (descriptor.startsWith("L")) {
                                    targets.add(descriptor.substring(1, descriptor.length() - 1));
                                }
                            }
                        });
                element(annotation, "targets")
                        .map(ForeignMixinRetargets::values)
                        .orElse(List.of())
                        .forEach(value -> {
                            if (value instanceof AnnotationValue.OfString name) {
                                targets.add(name.stringValue().replace('.', '/'));
                            }
                        });
            }
        }
        return targets;
    }

    private static String key(MethodModel method) {
        return method.methodName().stringValue() + method.methodType().stringValue();
    }

    static boolean isString(AnnotationValue value, String expected) {
        return value instanceof AnnotationValue.OfString text
                && MixinMemberNotation.canonical(text.stringValue()).equals(expected);
    }

    static Optional<AnnotationValue> element(Annotation annotation, String name) {
        return annotation.elements().stream()
                .filter(element -> element.name().equalsString(name))
                .map(AnnotationElement::value)
                .findFirst();
    }

    static List<AnnotationValue> values(AnnotationValue value) {
        return value instanceof AnnotationValue.OfArray array ? array.values() : List.of(value);
    }

    /**
     * A call in Mixin's target notation, {@code Lowner;name(arguments)return}; for a {@code method} selector the owner
     * and the descriptor may be absent (null).
     */
    record Call(String owner, String name, String descriptor) {

        /** The call, or empty unless {@code target} has an owner, a name and a method descriptor. */
        static Optional<Call> parse(String target) {
            Optional<Call> call = selector(target);
            return call.filter(found -> found.owner() != null && found.descriptor() != null);
        }

        /** A {@code method} selector without patterns: an optional owner, a name and an optional descriptor. */
        static Optional<Call> selector(String text) {
            if (text.isEmpty() || text.contains("*") || text.startsWith("/") || text.contains("{")) {
                return Optional.empty();
            }
            String owner = null;
            String rest = text;
            int semicolon = rest.indexOf(';');
            int parenthesis = rest.indexOf('(');
            if (rest.startsWith("L") && semicolon > 0 && (parenthesis < 0 || semicolon < parenthesis)) {
                owner = rest.substring(1, semicolon);
                rest = rest.substring(semicolon + 1);
                parenthesis = rest.indexOf('(');
            }
            if (rest.contains(":")) {
                return Optional.empty();
            }
            String name = parenthesis < 0 ? rest : rest.substring(0, parenthesis);
            String descriptor = parenthesis < 0 ? null : rest.substring(parenthesis);
            return name.isEmpty() ? Optional.empty() : Optional.of(new Call(owner, name, descriptor));
        }

        boolean matches(InvokeInstruction invoke) {
            return invoke.owner().asInternalName().equals(owner)
                    && invoke.name().equalsString(name)
                    && invoke.type().equalsString(descriptor);
        }
    }
}
