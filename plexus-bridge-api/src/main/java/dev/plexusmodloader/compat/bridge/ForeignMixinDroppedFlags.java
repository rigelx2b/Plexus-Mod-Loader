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
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.lang.reflect.AccessFlag;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * The {@link ForeignMixinRetarget.Kind#DROPPED_FLAG} rules (ADR-0051 82): an injection into a method with a trailing
 * {@code boolean} that the host's class does not have moves into the host's form without it.
 *
 * <p>An {@code @Inject} or {@code @ModifyArg} moves when its one {@code method} selector names the rule's {@code
 * replaced} with its descriptor, it has no {@code target} and no {@code locals}, and the patched class has {@code
 * replacement} and not {@code replaced}. A {@code @ModifyArg} handler and an {@code @Inject} handler with only the
 * callback do not see the method's arguments, so only the selector changes. An {@code @Inject} handler with the method's
 * arguments and the callback stays as a plain method, and a new handler with the host's arguments calls it with {@code
 * true} for the flag. Any other handler stays as written, and the host's Mixin reports it.
 */
final class ForeignMixinDroppedFlags {

    private static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    private static final String MODIFY_ARG = "Lorg/spongepowered/asm/mixin/injection/ModifyArg;";
    private static final String CALLBACKS = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo";
    private static final String SUFFIX = "$plexusWithoutFlag";

    private ForeignMixinDroppedFlags() {}

    /** {@code mixinClass} with the injections the rules move rewritten, or {@code mixinClass} itself when none moves. */
    static byte[] apply(
            byte[] mixinClass, List<ForeignMixinRetarget> rules, Function<String, Optional<ClassModel>> patchedClass) {
        List<ForeignMixinRetarget> flags = rules.stream()
                .filter(rule -> rule.kind() == ForeignMixinRetarget.Kind.DROPPED_FLAG)
                .filter(rule -> hostHasOnlyTheShorterForm(rule, patchedClass))
                .toList();
        if (flags.isEmpty()) {
            return mixinClass;
        }
        ClassModel mixin = ClassFile.of().parse(mixinClass);
        Map<MethodModel, Moved> moves = new HashMap<>();
        for (MethodModel method : mixin.methods()) {
            for (ForeignMixinRetarget rule : flags) {
                moved(method, rule).ifPresent(move -> moves.put(method, move));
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
                } else if (move.handler().isEmpty()) {
                    builder.with(RuntimeVisibleAnnotationsAttribute.of(move.annotations()));
                }
            });
            move.handler().ifPresent(descriptor -> addHandler(type, mixin, method, descriptor, move.annotations()));
        });
    }

    /**
     * A handler's annotations as they move.
     *
     * @param handler the descriptor of the handler to add, when the method's own does not fit the host's method
     */
    private record Moved(List<Annotation> annotations, Optional<MethodTypeDesc> handler) {}

    private static boolean hostHasOnlyTheShorterForm(
            ForeignMixinRetarget rule, Function<String, Optional<ClassModel>> patchedClass) {
        List<String> methods = patchedClass.apply(rule.targetClass()).stream()
                .flatMap(target -> target.methods().stream())
                .map(method ->
                        method.methodName().stringValue() + method.methodType().stringValue())
                .toList();
        return methods.contains(rule.replacement())
                && !methods.contains(rule.replaced())
                && rule.replaced().equals(rule.replacement().replace(")", "Z)"));
    }

    private static Optional<Moved> moved(MethodModel method, ForeignMixinRetarget rule) {
        List<Annotation> annotations = method.findAttribute(Attributes.runtimeVisibleAnnotations())
                .map(RuntimeVisibleAnnotationsAttribute::annotations)
                .orElse(List.of());
        List<Annotation> moved = new ArrayList<>();
        Optional<MethodTypeDesc> handler = Optional.empty();
        boolean changed = false;
        for (Annotation annotation : annotations) {
            boolean inject = annotation.className().equalsString(INJECT);
            if ((!inject && !annotation.className().equalsString(MODIFY_ARG)) || !names(annotation, rule)) {
                moved.add(annotation);
                continue;
            }
            if (inject) {
                List<ClassDesc> parameters = method.methodTypeSymbol().parameterList();
                boolean callbackLast = !parameters.isEmpty()
                        && parameters.getLast().descriptorString().startsWith(CALLBACKS);
                if (!callbackLast) {
                    return Optional.empty();
                }
                if (parameters.size() > 1) {
                    List<ClassDesc> arguments = MethodTypeDesc.ofDescriptor(
                                    rule.replaced().substring(rule.replaced().indexOf('(')))
                            .parameterList();
                    boolean staticButNotPrivate = method.flags().has(AccessFlag.STATIC)
                            && !method.flags().has(AccessFlag.PRIVATE);
                    if (!parameters.subList(0, parameters.size() - 1).equals(arguments) || staticButNotPrivate) {
                        return Optional.empty();
                    }
                    List<ClassDesc> shorter = new ArrayList<>(arguments.subList(0, arguments.size() - 1));
                    shorter.add(parameters.getLast());
                    handler = Optional.of(MethodTypeDesc.of(ConstantDescs.CD_void, shorter));
                }
            }
            moved.add(withSelector(annotation, rule));
            changed = true;
        }
        return changed ? Optional.of(new Moved(moved, handler)) : Optional.empty();
    }

    private static boolean names(Annotation injector, ForeignMixinRetarget rule) {
        return ForeignMixinRetargets.element(injector, "target").isEmpty()
                && ForeignMixinRetargets.element(injector, "locals").isEmpty()
                && ForeignMixinRetargets.soleSelector(injector)
                        .filter(call -> call.owner() == null || call.owner().equals(rule.targetClass()))
                        .filter(call -> rule.replaced().equals(call.name() + call.descriptor()))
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

    /** Adds the handler with the host's arguments, which calls {@code method} with {@code true} before the callback. */
    private static void addHandler(
            ClassBuilder type,
            ClassModel mixin,
            MethodModel method,
            MethodTypeDesc descriptor,
            List<Annotation> annotations) {
        boolean isStatic = method.flags().has(AccessFlag.STATIC);
        int flags = ClassFile.ACC_PRIVATE | (isStatic ? ClassFile.ACC_STATIC : 0);
        ClassDesc owner = mixin.thisClass().asSymbol();
        String name = method.methodName().stringValue();
        type.withMethod(
                name + SUFFIX,
                descriptor,
                flags,
                builder -> builder.with(RuntimeVisibleAnnotationsAttribute.of(annotations))
                        .withCode(code -> {
                            if (!isStatic) {
                                code.aload(0);
                            }
                            int last = descriptor.parameterCount() - 1;
                            for (int i = 0; i <= last; i++) {
                                if (i == last) {
                                    code.iconst_1();
                                }
                                code.loadLocal(TypeKind.from(descriptor.parameterType(i)), code.parameterSlot(i));
                            }
                            if (isStatic) {
                                code.invokestatic(owner, name, method.methodTypeSymbol());
                            } else {
                                code.invokevirtual(owner, name, method.methodTypeSymbol());
                            }
                            code.return_();
                        }));
    }
}
