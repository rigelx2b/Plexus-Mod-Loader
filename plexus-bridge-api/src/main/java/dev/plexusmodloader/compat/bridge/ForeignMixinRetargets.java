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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Rewrites another loader's mixin class for a host whose patch moved a call that the mixin injects right after ({@link
 * ForeignMixinRetarget}, ADR-0051 67). Only the {@code target} string of a matching {@code @At} changes; the rest of the
 * class is copied as it is.
 *
 * <p>An {@code @Inject} (visible or invisible annotation of a method) moves when the class's {@code @Mixin} ({@code value}
 * or {@code targets}) names the rule's {@code targetClass}; its {@code method} is one selector naming the rule's method,
 * with or without a descriptor (and owner); it has no {@code slice} and no {@code target}; and it has exactly one {@code
 * @At}, with {@code value = "INVOKE"}, {@code target} equal to the rule's {@code replaced} and {@code shift = AFTER}, and no
 * other element but {@code remap}. Before it moves, the patched {@code targetClass} is read: each method the selector names
 * calls {@code replacement} exactly once and never calls {@code replaced}, and {@code replacement}, declared in {@code
 * targetClass}, makes {@code replaced} as its last call, right before a return. Otherwise the injection stays as written,
 * and the host's Mixin reports it as it would without the rule. Early returns in {@code replacement} before that call are
 * not looked at.
 *
 * <p>Thread: stateless.
 */
@ApiStability(StabilityLevel.INTERNAL)
public final class ForeignMixinRetargets {

    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    private static final Set<String> AT_ELEMENTS = Set.of("value", "target", "shift", "remap");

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
        // The rewritten annotations attributes by method (name and descriptor).
        Map<String, List<Attribute<?>>> rewritten = new HashMap<>();
        for (MethodModel method : mixin.methods()) {
            boolean changed = false;
            List<Attribute<?>> attributes = new ArrayList<>();
            for (Attribute<?> attribute : method.attributes()) {
                if (attribute instanceof RuntimeVisibleAnnotationsAttribute visible) {
                    List<Annotation> read = visible.annotations();
                    List<Annotation> annotations = rewrite(read, candidates, patchedClass);
                    changed |= annotations != read;
                    attributes.add(RuntimeVisibleAnnotationsAttribute.of(annotations));
                } else if (attribute instanceof RuntimeInvisibleAnnotationsAttribute invisible) {
                    List<Annotation> read = invisible.annotations();
                    List<Annotation> annotations = rewrite(read, candidates, patchedClass);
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

    /** {@code annotations} with each {@code @Inject} a rule moves rewritten; the same list when none moves. */
    private static List<Annotation> rewrite(
            List<Annotation> annotations,
            List<ForeignMixinRetarget> rules,
            Function<String, Optional<ClassModel>> patchedClass) {
        List<Annotation> result = new ArrayList<>(annotations.size());
        boolean changed = false;
        for (Annotation annotation : annotations) {
            Annotation moved = annotation;
            if (annotation.className().equalsString(INJECT)) {
                for (ForeignMixinRetarget rule : rules) {
                    Optional<Annotation> retargeted = retarget(annotation, rule, patchedClass);
                    if (retargeted.isPresent()) {
                        moved = retargeted.get();
                        break;
                    }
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
        if (!fits || !patchedShape(rule, named.get().descriptor(), patchedClass)) {
            return Optional.empty();
        }
        List<AnnotationElement> atElements = new ArrayList<>();
        for (AnnotationElement element : at.elements()) {
            atElements.add(
                    element.name().equalsString("target")
                            ? AnnotationElement.ofString("target", rule.replacement())
                            : element);
        }
        AnnotationValue movedAt = AnnotationValue.ofAnnotation(Annotation.of(at.className(), atElements));
        AnnotationValue newAt =
                atValue.get() instanceof AnnotationValue.OfArray ? AnnotationValue.ofArray(movedAt) : movedAt;
        List<AnnotationElement> injectElements = new ArrayList<>();
        for (AnnotationElement element : inject.elements()) {
            injectElements.add(element.name().equalsString("at") ? AnnotationElement.of("at", newAt) : element);
        }
        return Optional.of(Annotation.of(inject.className(), injectElements));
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

    private static List<Instruction> instructions(CodeAttribute code) {
        List<Instruction> instructions = new ArrayList<>();
        code.elementList().forEach(element -> {
            if (element instanceof Instruction instruction) {
                instructions.add(instruction);
            }
        });
        return instructions;
    }

    private static List<InvokeInstruction> invokes(MethodModel method) {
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

    private static boolean isString(AnnotationValue value, String expected) {
        return value instanceof AnnotationValue.OfString text
                && text.stringValue().equals(expected);
    }

    private static Optional<AnnotationValue> element(Annotation annotation, String name) {
        return annotation.elements().stream()
                .filter(element -> element.name().equalsString(name))
                .map(AnnotationElement::value)
                .findFirst();
    }

    private static List<AnnotationValue> values(AnnotationValue value) {
        return value instanceof AnnotationValue.OfArray array ? array.values() : List.of(value);
    }

    /**
     * A call in Mixin's target notation, {@code Lowner;name(arguments)return}; for a {@code method} selector the owner
     * and the descriptor may be absent (null).
     */
    private record Call(String owner, String name, String descriptor) {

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
