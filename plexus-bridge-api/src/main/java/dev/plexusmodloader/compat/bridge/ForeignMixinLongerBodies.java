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
 * {@code LONGER_BODY}, {@code replaced} does not. For {@code LONGER_BODY} its one {@code @At} may instead be a plain
 * {@code HEAD} (no {@code target}, {@code shift} or {@code by}) when the handler captures no locals and takes nothing
 * after the callback: {@code replaced} only calls {@code replacement}, so the head of {@code replacement} runs once on
 * either path (ADR-0051 136). Its selector then names {@code replacement} with its descriptor. A
 * handler that takes the method's arguments stays as a plain method, and a new handler takes the host's arguments, then
 * the callback and the handler's parameters after it (with {@code locals}, the captured locals; otherwise only
 * MixinExtras' {@code @Local} and other sugar; with their parameter annotations), and calls it without the extra
 * arguments. The captured locals are not compared here: the host's Mixin, and before it Plexus's check of the Forge mod,
 * compare them at the moved point. Any other handler stays as written, and the host's Mixin reports it.
 *
 * <p>A {@link ForeignMixinRetarget.Kind#LOCAL_TO_ARGUMENT} rule applies where the patched class has the host's form and
 * not {@code replaced}, both return the same type, and the rule has a map. An {@code @Inject} moves as for {@code
 * ADDED_ARGUMENT} when its handler takes {@code replaced}'s arguments, the callback and then only captured locals, has
 * no parameter annotations, and the map gives each of these values a host value of the same type. The new handler takes
 * the host's arguments, the callback and the host's locals the map names (which must be the first ones, without a gap),
 * and passes each value to the old handler by the map.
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
            } else if (rule.kind() == ForeignMixinRetarget.Kind.LOCAL_TO_ARGUMENT) {
                localToArgumentCalls(rule, patchedClass).ifPresent(calls -> bodies.put(rule, calls));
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
                } else if (move.handler() == null) {
                    builder.with(RuntimeVisibleAnnotationsAttribute.of(move.annotations()));
                }
            });
            if (move.handler() != null) {
                addHandler(type, mixin, method, move);
            }
        });
    }

    /**
     * A handler's annotations as they move.
     *
     * @param handler the new handler's descriptor; null when the handler does not take the method's arguments and only
     *     its selector changes
     * @param sources for each of the handler's parameters, the new handler's parameter it is given
     * @param extra how many parameters without annotations the new handler has before the handler's {@code arguments}th
     *     (its extra arguments), for the parameter annotations
     * @param arguments how many of the handler's parameters are the method's arguments
     */
    private record Moved(
            List<Annotation> annotations, MethodTypeDesc handler, int[] sources, int extra, int arguments) {}

    /** The rule's host method, name and descriptor, without a {@code LOCAL_TO_ARGUMENT} rule's map. */
    static String hostMethod(ForeignMixinRetarget rule) {
        int map = rule.replacement().indexOf('#');
        return map < 0 ? rule.replacement() : rule.replacement().substring(0, map);
    }

    /**
     * A {@code LOCAL_TO_ARGUMENT} rule's map: for each of the other loader's arguments, then each of its locals after
     * them, the index of the host's value, counting the host's arguments and then its locals after them; empty when the
     * rule has no valid map.
     */
    private static Optional<int[]> map(ForeignMixinRetarget rule) {
        int at = rule.replacement().indexOf('#');
        if (at < 0) {
            return Optional.empty();
        }
        try {
            int[] map = java.util.Arrays.stream(
                            rule.replacement().substring(at + 1).split(","))
                    .mapToInt(Integer::parseInt)
                    .toArray();
            return java.util.Arrays.stream(map).allMatch(index -> index >= 0) ? Optional.of(map) : Optional.empty();
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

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

    /**
     * For a {@link ForeignMixinRetarget.Kind#LOCAL_TO_ARGUMENT} rule, the calls the host's method makes, when the patched
     * class has it and not {@code replaced}, both return the same type and the rule has a map; empty otherwise.
     */
    private static Optional<List<String>> localToArgumentCalls(
            ForeignMixinRetarget rule, Function<String, Optional<ClassModel>> patchedClass) {
        Optional<ClassModel> target = patchedClass.apply(rule.targetClass());
        String host = hostMethod(rule);
        if (target.isEmpty()
                || map(rule).isEmpty()
                || method(target.get(), rule.replaced()).isPresent()
                || rule.replaced().indexOf('(') <= 0
                || host.indexOf('(') <= 0) {
            return Optional.empty();
        }
        Optional<MethodModel> hostForm = method(target.get(), host);
        if (hostForm.isEmpty()) {
            return Optional.empty();
        }
        MethodTypeDesc other = MethodTypeDesc.ofDescriptor(
                rule.replaced().substring(rule.replaced().indexOf('(')));
        return other.returnType().equals(hostForm.get().methodTypeSymbol().returnType())
                ? Optional.of(calls(hostForm.get()))
                : Optional.empty();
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
        Moved handler = null;
        boolean changed = false;
        for (Annotation annotation : annotations) {
            if (!annotation.className().equalsString(INJECT) || !names(annotation, rule, movedCalls)) {
                moved.add(annotation);
                continue;
            }
            MethodTypeDesc shorter = MethodTypeDesc.ofDescriptor(
                    rule.replaced().substring(rule.replaced().indexOf('(')));
            String host = hostMethod(rule);
            MethodTypeDesc longer = MethodTypeDesc.ofDescriptor(host.substring(host.indexOf('(')));
            List<ClassDesc> parameters = method.methodTypeSymbol().parameterList();
            int callback = callbackIndex(parameters);
            // locals = NO_CAPTURE, Mixin's default written out, captures nothing.
            boolean captures = ForeignMixinRetargets.element(annotation, "locals")
                    .filter(value -> !(value instanceof AnnotationValue.OfEnum constant
                            && constant.constantName().equalsString("NO_CAPTURE")))
                    .isPresent();
            if (callback < 0 || (!captures && !sugarOnly(method, callback + 1))) {
                return Optional.empty();
            }
            // At the head no local is set yet; a captured one could name another value in the longer form.
            if (atHead(annotation) && (captures || callback != parameters.size() - 1)) {
                return Optional.empty();
            }
            if (rule.kind() == ForeignMixinRetarget.Kind.LOCAL_TO_ARGUMENT) {
                Optional<Moved> mapped = mapped(method, rule, shorter, longer, callback, captures);
                if (mapped.isEmpty()) {
                    return Optional.empty();
                }
                handler = mapped.get();
            } else if (callback > 0) {
                boolean staticButNotPrivate =
                        method.flags().has(AccessFlag.STATIC) && !method.flags().has(AccessFlag.PRIVATE);
                if (!parameters.subList(0, callback).equals(shorter.parameterList()) || staticButNotPrivate) {
                    return Optional.empty();
                }
                List<ClassDesc> extra =
                        longer.parameterList().subList(shorter.parameterCount(), longer.parameterCount());
                List<ClassDesc> handlerParameters = new ArrayList<>(parameters);
                handlerParameters.addAll(callback, extra);
                int[] sources = new int[parameters.size()];
                for (int i = 0; i < sources.length; i++) {
                    sources[i] = i < callback ? i : i + extra.size();
                }
                handler = new Moved(
                        List.of(),
                        MethodTypeDesc.of(method.methodTypeSymbol().returnType(), handlerParameters),
                        sources,
                        extra.size(),
                        callback);
            }
            moved.add(withSelector(annotation, rule));
            changed = true;
        }
        if (!changed) {
            return Optional.empty();
        }
        return Optional.of(
                handler == null
                        ? new Moved(moved, null, new int[0], 0, 0)
                        : new Moved(moved, handler.handler(), handler.sources(), handler.extra(), handler.arguments()));
    }

    /**
     * For a {@code LOCAL_TO_ARGUMENT} rule, the new handler of {@code method}, which takes the other loader's arguments
     * ({@code shorter}) before its callback, at {@code callback}, and captured locals after it: the host's arguments
     * ({@code longer}), the callback, and the host's locals the map names, each of the type of the handler's parameter
     * that the map gives it to. Empty when a type differs, the map leaves a gap among the host's locals or is too short,
     * or the handler has parameter annotations.
     */
    private static Optional<Moved> mapped(
            MethodModel method,
            ForeignMixinRetarget rule,
            MethodTypeDesc shorter,
            MethodTypeDesc longer,
            int callback,
            boolean captures) {
        List<ClassDesc> parameters = method.methodTypeSymbol().parameterList();
        int[] map = map(rule).orElseThrow();
        int values = parameters.size() - 1;
        boolean annotated = method.findAttribute(Attributes.runtimeInvisibleParameterAnnotations())
                        .isPresent()
                || method.findAttribute(Attributes.runtimeVisibleParameterAnnotations())
                        .isPresent();
        if (!parameters.subList(0, callback).equals(shorter.parameterList())
                || callback != shorter.parameterCount()
                || map.length < values
                || annotated
                || (method.flags().has(AccessFlag.STATIC) && !method.flags().has(AccessFlag.PRIVATE))) {
            return Optional.empty();
        }
        int hostArguments = longer.parameterCount();
        Map<Integer, ClassDesc> hostLocals = new HashMap<>();
        for (int value = 0; value < values; value++) {
            ClassDesc type = parameters.get(value < callback ? value : value + 1);
            int index = map[value];
            if (index < hostArguments) {
                if (!longer.parameterType(index).equals(type)) {
                    return Optional.empty();
                }
            } else if (!type.equals(hostLocals.getOrDefault(index - hostArguments, type))) {
                return Optional.empty();
            } else {
                hostLocals.put(index - hostArguments, type);
            }
        }
        List<ClassDesc> handlerParameters = new ArrayList<>(longer.parameterList());
        handlerParameters.add(parameters.get(callback));
        for (int local = 0; local < hostLocals.size(); local++) {
            if (!hostLocals.containsKey(local)) {
                return Optional.empty();
            }
            handlerParameters.add(hostLocals.get(local));
        }
        if (!hostLocals.isEmpty() && !captures) {
            return Optional.empty();
        }
        int[] sources = new int[parameters.size()];
        for (int i = 0; i < sources.length; i++) {
            if (i == callback) {
                sources[i] = hostArguments;
            } else {
                int index = map[i < callback ? i : i - 1];
                sources[i] = index < hostArguments ? index : index + 1;
            }
        }
        return Optional.of(new Moved(
                List.of(),
                MethodTypeDesc.of(method.methodTypeSymbol().returnType(), handlerParameters),
                sources,
                0,
                0));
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
        if (rule.kind() == ForeignMixinRetarget.Kind.LONGER_BODY && atHead(injector)) {
            return true;
        }
        return ForeignMixinRetargets.element(at, "value")
                        .filter(value -> ForeignMixinRetargets.isString(value, "INVOKE"))
                        .isPresent()
                && ForeignMixinRetargets.element(at, "target")
                        .filter(value -> value instanceof AnnotationValue.OfString call
                                && movedCalls.contains(call.stringValue()))
                        .isPresent();
    }

    /** Whether the injector's one {@code @At} is {@code HEAD}, with no {@code target}, {@code shift} or {@code by}. */
    private static boolean atHead(Annotation injector) {
        List<AnnotationValue> points = ForeignMixinRetargets.element(injector, "at")
                .map(ForeignMixinRetargets::values)
                .orElse(List.of());
        if (points.size() != 1 || !(points.getFirst() instanceof AnnotationValue.OfAnnotation nested)) {
            return false;
        }
        Annotation at = nested.annotation();
        return ForeignMixinRetargets.element(at, "value")
                        .filter(value -> ForeignMixinRetargets.isString(value, "HEAD"))
                        .isPresent()
                && at.elements().stream().allMatch(element -> element.name().equalsString("value"));
    }

    private static Annotation withSelector(Annotation injector, ForeignMixinRetarget rule) {
        List<AnnotationElement> elements = new ArrayList<>();
        for (AnnotationElement element : injector.elements()) {
            if (element.name().equalsString("method")) {
                AnnotationValue selector = AnnotationValue.ofString(hostMethod(rule));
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
        MethodTypeDesc descriptor = move.handler();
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
                for (int source : move.sources()) {
                    code.loadLocal(TypeKind.from(descriptor.parameterType(source)), code.parameterSlot(source));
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
        for (int i = 0; i < move.extra(); i++) {
            result.add(move.arguments(), List.of());
        }
        return result;
    }
}
