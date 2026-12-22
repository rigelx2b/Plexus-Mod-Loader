package dev.plexusmodloader.compat.bridge;

import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassBuilder;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.classfile.instruction.InvokeInstruction;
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
 * The {@link ForeignMixinRetarget.Kind#CONVERTED_LIST} rules (ADR-0051 97): a {@code @ModifyVariable} that changes a
 * list argument whose elements the host's method takes in another type.
 *
 * <p>A rule applies when every method of the patched {@code targetClass} named the rule's {@code method} with exactly one
 * {@code List} argument calls {@code replaced}, there is one such method, and {@code replacement} is a static method
 * {@code (List, List)List}. A handler moves when it is private, its descriptor is {@code (List)List}, and its visible
 * {@code @ModifyVariable} has one {@code method} selector naming the rule's method (with that method's descriptor or
 * none), one {@code @At} with {@code value = "HEAD"} and nothing but {@code remap}, and no element but {@code at}, {@code
 * method}, {@code remap}, {@code argsOnly} (at the head the arguments are the only variables, so either value names the
 * same list) and an {@code ordinal} of 0. Then the handler keeps its other annotations as a plain method, and
 * a new private handler with the {@code @ModifyVariable} (of the same {@code static}-ness) calls it with a new empty
 * {@code ArrayList} and returns {@code replacement(hostList, answer)}. Any other handler stays as written, and the host's
 * Mixin reads it as before.
 */
final class ForeignMixinConvertedLists {

    private static final String MODIFY_VARIABLE = "Lorg/spongepowered/asm/mixin/injection/ModifyVariable;";
    private static final String LIST = "Ljava/util/List;";
    private static final String HANDLER = "(" + LIST + ")" + LIST;
    private static final String CONVERTER = "(" + LIST + LIST + ")" + LIST;
    private static final Set<String> ELEMENTS = Set.of("at", "method", "remap", "argsOnly", "ordinal");
    private static final String SUFFIX = "$plexusConverted";

    private ForeignMixinConvertedLists() {}

    /** {@code mixinClass} with the handlers the rules move rewritten, or {@code mixinClass} itself when none moves. */
    static byte[] apply(
            byte[] mixinClass, List<ForeignMixinRetarget> rules, Function<String, Optional<ClassModel>> patchedClass) {
        Map<ForeignMixinRetarget, String> lists = new HashMap<>();
        for (ForeignMixinRetarget rule : rules) {
            if (rule.kind() == ForeignMixinRetarget.Kind.CONVERTED_LIST) {
                hostMethod(rule, patchedClass).ifPresent(descriptor -> lists.put(rule, descriptor));
            }
        }
        if (lists.isEmpty()) {
            return mixinClass;
        }
        ClassModel mixin = ClassFile.of().parse(mixinClass);
        Map<MethodModel, Moved> moves = new HashMap<>();
        for (MethodModel method : mixin.methods()) {
            lists.forEach(
                    (rule, descriptor) -> moved(method, rule, descriptor).ifPresent(move -> moves.put(method, move)));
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
                } else if (!move.kept().isEmpty()) {
                    builder.with(RuntimeVisibleAnnotationsAttribute.of(move.kept()));
                }
            });
            addHandler(type, mixin, method, move);
        });
    }

    /**
     * A handler as it moves.
     *
     * @param kept the handler's other visible annotations
     * @param injector its {@code @ModifyVariable}, which the new handler takes
     * @param converter the rule's {@code replacement}
     */
    private record Moved(List<Annotation> kept, Annotation injector, ForeignMixinRetargets.Call converter) {}

    /** The descriptor of the one host method the rule names, when the patched class has the rule's shape. */
    private static Optional<String> hostMethod(
            ForeignMixinRetarget rule, Function<String, Optional<ClassModel>> patchedClass) {
        Optional<ForeignMixinRetargets.Call> reads = ForeignMixinRetargets.Call.parse(rule.replaced());
        Optional<ForeignMixinRetargets.Call> converter = ForeignMixinRetargets.Call.parse(rule.replacement());
        Optional<ClassModel> target = patchedClass.apply(rule.targetClass());
        if (reads.isEmpty()
                || converter.isEmpty()
                || !converter.get().descriptor().equals(CONVERTER)
                || target.isEmpty()) {
            return Optional.empty();
        }
        List<MethodModel> methods = target.get().methods().stream()
                .filter(method -> method.methodName().equalsString(rule.method())
                        && method.methodTypeSymbol().parameterList().stream()
                                        .filter(parameter ->
                                                parameter.descriptorString().equals(LIST))
                                        .count()
                                == 1)
                .toList();
        if (methods.size() != 1) {
            return Optional.empty();
        }
        MethodModel method = methods.getFirst();
        boolean readsTheList = method.findAttribute(Attributes.code()).stream()
                .flatMap(code -> code.elementList().stream())
                .anyMatch(element -> element instanceof InvokeInstruction invoke
                        && reads.get().matches(invoke));
        return readsTheList ? Optional.of(method.methodType().stringValue()) : Optional.empty();
    }

    private static Optional<Moved> moved(MethodModel method, ForeignMixinRetarget rule, String hostDescriptor) {
        if (!method.methodType().equalsString(HANDLER) || !method.flags().has(AccessFlag.PRIVATE)) {
            return Optional.empty();
        }
        List<Annotation> annotations = method.findAttribute(Attributes.runtimeVisibleAnnotations())
                .map(RuntimeVisibleAnnotationsAttribute::annotations)
                .orElse(List.of());
        List<Annotation> kept = new ArrayList<>();
        Annotation injector = null;
        for (Annotation annotation : annotations) {
            if (injector == null && fits(annotation, rule, hostDescriptor)) {
                injector = annotation;
            } else {
                kept.add(annotation);
            }
        }
        return injector == null
                ? Optional.empty()
                : Optional.of(new Moved(
                        List.copyOf(kept),
                        injector,
                        ForeignMixinRetargets.Call.parse(rule.replacement()).orElseThrow()));
    }

    private static boolean fits(Annotation annotation, ForeignMixinRetarget rule, String hostDescriptor) {
        if (!annotation.className().equalsString(MODIFY_VARIABLE)
                || !annotation.elements().stream()
                        .allMatch(element -> ELEMENTS.contains(element.name().stringValue()))) {
            return false;
        }
        boolean firstOrdinal = ForeignMixinRetargets.element(annotation, "ordinal")
                .map(value -> value instanceof AnnotationValue.OfInt ordinal && ordinal.intValue() == 0)
                .orElse(true);
        boolean names = ForeignMixinRetargets.soleSelector(annotation)
                .filter(call -> call.owner() == null || call.owner().equals(rule.targetClass()))
                .filter(call -> call.name().equals(rule.method()))
                .filter(call -> call.descriptor() == null || call.descriptor().equals(hostDescriptor))
                .isPresent();
        List<AnnotationValue> points = ForeignMixinRetargets.element(annotation, "at")
                .map(value -> value instanceof AnnotationValue.OfArray array ? array.values() : List.of(value))
                .orElse(List.of());
        boolean atHead = points.size() == 1
                && points.getFirst() instanceof AnnotationValue.OfAnnotation nested
                && nested.annotation().elements().stream()
                        .allMatch(element ->
                                Set.of("value", "remap").contains(element.name().stringValue()))
                && ForeignMixinRetargets.element(nested.annotation(), "value")
                        .filter(value -> value instanceof AnnotationValue.OfString text
                                && text.stringValue().equals("HEAD"))
                        .isPresent();
        return firstOrdinal && names && atHead;
    }

    /** Adds the handler that calls {@code method} with an empty list and converts its answer for the host. */
    private static void addHandler(ClassBuilder type, ClassModel mixin, MethodModel method, Moved move) {
        boolean isStatic = method.flags().has(AccessFlag.STATIC);
        int flags = ClassFile.ACC_PRIVATE | (isStatic ? ClassFile.ACC_STATIC : 0);
        ClassDesc owner = mixin.thisClass().asSymbol();
        ClassDesc arrayList = ClassDesc.ofInternalName("java/util/ArrayList");
        String name = method.methodName().stringValue();
        MethodTypeDesc descriptor = MethodTypeDesc.ofDescriptor(HANDLER);
        type.withMethod(
                name + SUFFIX,
                descriptor,
                flags,
                builder -> builder.with(RuntimeVisibleAnnotationsAttribute.of(move.injector()))
                        .withCode(code -> {
                            code.aload(code.parameterSlot(0));
                            if (!isStatic) {
                                code.aload(0);
                            }
                            code.new_(arrayList)
                                    .dup()
                                    .invokespecial(arrayList, "<init>", MethodTypeDesc.ofDescriptor("()V"));
                            if (isStatic) {
                                code.invokestatic(owner, name, descriptor);
                            } else {
                                code.invokevirtual(owner, name, descriptor);
                            }
                            code.invokestatic(
                                            ClassDesc.ofInternalName(
                                                    move.converter().owner()),
                                            move.converter().name(),
                                            MethodTypeDesc.ofDescriptor(CONVERTER))
                                    .areturn();
                        }));
    }
}
