package dev.plexusmodloader.compat.bridge;

import java.lang.classfile.AccessFlags;
import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassBuilder;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassHierarchyResolver;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeModel;
import java.lang.classfile.MethodElement;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.TypeKind;
import java.lang.classfile.attribute.MethodParametersAttribute;
import java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeInvisibleParameterAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleParameterAnnotationsAttribute;
import java.lang.classfile.attribute.SignatureAttribute;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.lang.reflect.AccessFlag;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * The {@link ForeignMixinRetarget.Kind#DROPPED_ARGUMENT} rules (ADR-0051 114): a mixin of a method with one more
 * argument at the end than the host's form moves to the host's form.
 *
 * <p>A rule applies when its {@code replacement} is the host's name and descriptor, {@code #}, and a static method in
 * call notation; {@code replaced} has the same name and return type and the host's arguments followed by one of a
 * reference type; the static method takes the host's arguments and returns that type; and the patched class has the
 * host's form and not {@code replaced}.
 *
 * <p>An injector moves when its one {@code method} selector names {@code replaced} with its descriptor and it has no
 * {@code target} and no {@code locals}. An {@code @Inject} handler with only the callback, and any other injector whose
 * handler takes no parameter of the dropped type, keep their handler: only the selector changes. An {@code @Inject}
 * handler with the method's arguments and the callback stays as a plain method, and a new handler with the host's
 * arguments calls it with the static method's value for the dropped one. A {@code @Shadow} method of {@code replaced}
 * gets the host's descriptor and a body that throws, as Mixin replaces it, and each call the mixin class makes of it
 * drops the argument first. Any other handler stays as written, and the host's Mixin reports it.
 *
 * <p>Thread: stateless.
 */
final class ForeignMixinDroppedArguments {

    private static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    private static final String SHADOW = "Lorg/spongepowered/asm/mixin/Shadow;";
    private static final String CALLBACKS = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo";
    private static final String SUFFIX = "$plexusWithoutArgument";

    /** The injectors other than {@code @Inject} whose handler keeps fitting when only the selector changes. */
    private static final Set<String> OTHER_INJECTORS = Set.of(
            "Lorg/spongepowered/asm/mixin/injection/ModifyArg;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyArgs;",
            "Lorg/spongepowered/asm/mixin/injection/Redirect;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyConstant;",
            "Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;",
            "Lcom/llamalad7/mixinextras/injector/ModifyExpressionValue;",
            "Lcom/llamalad7/mixinextras/injector/ModifyReceiver;",
            "Lcom/llamalad7/mixinextras/injector/ModifyReturnValue;",
            "Lcom/llamalad7/mixinextras/injector/WrapWithCondition;",
            "Lcom/llamalad7/mixinextras/injector/v2/WrapWithCondition;");

    private ForeignMixinDroppedArguments() {}

    /**
     * A rule that applies.
     *
     * @param name the method's name
     * @param longer {@code replaced}'s descriptor
     * @param shorter the host's descriptor
     * @param value the static method that gives the dropped argument
     */
    private record Dropped(
            ForeignMixinRetarget rule,
            String name,
            MethodTypeDesc longer,
            MethodTypeDesc shorter,
            ForeignMixinRetargets.Call value) {

        ClassDesc type() {
            return longer.parameterType(longer.parameterCount() - 1);
        }
    }

    /**
     * A handler's annotations as they move.
     *
     * @param visible the method's visible annotations after the move, or null when they do not change
     * @param invisible the same for its invisible annotations
     * @param handler the descriptor of the handler to add, when the method's own does not fit the host's method; the
     *     annotations then go to that handler
     */
    private record Moved(
            List<Annotation> visible, List<Annotation> invisible, Optional<MethodTypeDesc> handler, Dropped rule) {}

    /** {@code mixinClass} with what the rules move rewritten, or {@code mixinClass} itself when nothing moves. */
    static byte[] apply(
            byte[] mixinClass, List<ForeignMixinRetarget> rules, Function<String, Optional<ClassModel>> patchedClass) {
        List<Dropped> dropped = rules.stream()
                .filter(rule -> rule.kind() == ForeignMixinRetarget.Kind.DROPPED_ARGUMENT)
                .flatMap(rule -> applying(rule, patchedClass).stream())
                .toList();
        if (dropped.isEmpty()) {
            return mixinClass;
        }
        ClassModel mixin = ClassFile.of().parse(mixinClass);
        String self = mixin.thisClass().asInternalName();
        Map<String, Moved> moves = new HashMap<>();
        Map<String, Dropped> shadows = new HashMap<>();
        for (MethodModel method : mixin.methods()) {
            for (Dropped rule : dropped) {
                moved(method, rule).ifPresent(move -> moves.put(key(method), move));
                if (shadows(method, rule)) {
                    shadows.put(key(method), rule);
                }
            }
        }
        if (moves.isEmpty() && shadows.isEmpty()) {
            return mixinClass;
        }
        List<Dropped> shadowed = List.copyOf(shadows.values());
        ClassFile files = ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(
                ClassHierarchyResolver.defaultResolver().orElse(gameHierarchy(patchedClass))));
        return files.transformClass(mixin, (type, element) -> {
            if (!(element instanceof MethodModel method)) {
                type.with(element);
                return;
            }
            Dropped shadow = shadows.get(key(method));
            if (shadow != null) {
                addShadow(type, method, shadow);
                return;
            }
            Moved move = moves.get(key(method));
            boolean calls = !shadowed.isEmpty()
                    && callsOf(method, self, shadowed).findAny().isPresent();
            if (move == null && !calls) {
                type.with(element);
                return;
            }
            type.transformMethod(method, (builder, part) -> {
                if (move != null && part instanceof RuntimeVisibleAnnotationsAttribute) {
                    if (move.visible() == null) {
                        builder.with(part);
                    } else if (move.handler().isEmpty()) {
                        builder.with(RuntimeVisibleAnnotationsAttribute.of(move.visible()));
                    }
                } else if (move != null && part instanceof RuntimeInvisibleAnnotationsAttribute) {
                    if (move.invisible() == null) {
                        builder.with(part);
                    } else if (move.handler().isEmpty()) {
                        builder.with(RuntimeInvisibleAnnotationsAttribute.of(move.invisible()));
                    }
                } else if (calls && part instanceof CodeModel code) {
                    builder.transformCode(code, (codeBuilder, instruction) -> {
                        Optional<Dropped> call = instruction instanceof InvokeInstruction invoke
                                ? callOf(invoke, self, shadowed)
                                : Optional.empty();
                        if (call.isEmpty()) {
                            codeBuilder.with(instruction);
                            return;
                        }
                        InvokeInstruction invoke = (InvokeInstruction) instruction;
                        codeBuilder.pop();
                        codeBuilder.invoke(
                                invoke.opcode(),
                                invoke.owner().asSymbol(),
                                invoke.name().stringValue(),
                                call.get().shorter(),
                                invoke.isInterface());
                    });
                } else {
                    builder.with(part);
                }
            });
            if (move != null && move.handler().isPresent()) {
                addHandler(type, mixin, method, move);
            }
        });
    }

    /** {@code rule} as it applies to the patched class, or empty when it does not. */
    private static Optional<Dropped> applying(
            ForeignMixinRetarget rule, Function<String, Optional<ClassModel>> patchedClass) {
        int hash = rule.replacement().indexOf('#');
        int replacedStart = rule.replaced().indexOf('(');
        if (hash < 0 || replacedStart <= 0) {
            return Optional.empty();
        }
        String host = rule.replacement().substring(0, hash);
        int hostStart = host.indexOf('(');
        Optional<ForeignMixinRetargets.Call> value =
                ForeignMixinRetargets.Call.parse(rule.replacement().substring(hash + 1));
        String name = rule.replaced().substring(0, replacedStart);
        if (hostStart <= 0 || value.isEmpty() || !host.substring(0, hostStart).equals(name)) {
            return Optional.empty();
        }
        MethodTypeDesc longer;
        MethodTypeDesc shorter;
        MethodTypeDesc valueType;
        try {
            longer = MethodTypeDesc.ofDescriptor(rule.replaced().substring(replacedStart));
            shorter = MethodTypeDesc.ofDescriptor(host.substring(hostStart));
            valueType = MethodTypeDesc.ofDescriptor(value.get().descriptor());
        } catch (IllegalArgumentException e) {
            // Not descriptors: the rule does not apply, as for any other shape it does not describe.
            return Optional.empty();
        }
        int count = shorter.parameterCount();
        if (longer.parameterCount() != count + 1
                || !longer.returnType().equals(shorter.returnType())
                || !longer.parameterList().subList(0, count).equals(shorter.parameterList())
                || longer.parameterType(count).isPrimitive()
                || !valueType.parameterList().equals(shorter.parameterList())
                || !valueType.returnType().equals(longer.parameterType(count))) {
            return Optional.empty();
        }
        List<String> methods = patchedClass.apply(rule.targetClass()).stream()
                .flatMap(target -> target.methods().stream())
                .map(method ->
                        method.methodName().stringValue() + method.methodType().stringValue())
                .toList();
        if (!methods.contains(host) || methods.contains(rule.replaced())) {
            return Optional.empty();
        }
        return Optional.of(new Dropped(rule, name, longer, shorter, value.get()));
    }

    private static Optional<Moved> moved(MethodModel method, Dropped rule) {
        List<Annotation> visible = method.findAttribute(Attributes.runtimeVisibleAnnotations())
                .map(RuntimeVisibleAnnotationsAttribute::annotations)
                .orElse(List.of());
        List<Annotation> invisible = method.findAttribute(Attributes.runtimeInvisibleAnnotations())
                .map(RuntimeInvisibleAnnotationsAttribute::annotations)
                .orElse(List.of());
        Optional<Optional<MethodTypeDesc>> visibleHandler = handler(method, visible, rule);
        Optional<Optional<MethodTypeDesc>> invisibleHandler = handler(method, invisible, rule);
        if (visibleHandler.isEmpty() && invisibleHandler.isEmpty()) {
            return Optional.empty();
        }
        Optional<MethodTypeDesc> handler =
                visibleHandler.flatMap(found -> found).or(() -> invisibleHandler.flatMap(found -> found));
        if (handler.isPresent() && visibleHandler.isPresent() && invisibleHandler.isPresent()) {
            // A handler moved by annotations of both kinds is not a shape these rules describe.
            return Optional.empty();
        }
        return Optional.of(new Moved(
                visibleHandler.isPresent() ? withSelectors(visible, rule) : null,
                invisibleHandler.isPresent() ? withSelectors(invisible, rule) : null,
                handler,
                rule));
    }

    /**
     * For the injectors in {@code annotations} that name {@code rule}: empty when none does or one cannot move; else the
     * handler to add, if the method's own does not fit the host's method.
     */
    private static Optional<Optional<MethodTypeDesc>> handler(
            MethodModel method, List<Annotation> annotations, Dropped rule) {
        Optional<MethodTypeDesc> handler = Optional.empty();
        boolean found = false;
        List<ClassDesc> parameters = method.methodTypeSymbol().parameterList();
        for (Annotation annotation : annotations) {
            String type = annotation.className().stringValue();
            boolean inject = type.equals(INJECT);
            if ((!inject && !OTHER_INJECTORS.contains(type)) || !names(annotation, rule)) {
                continue;
            }
            if (!inject) {
                if (parameters.contains(rule.type())) {
                    return Optional.empty();
                }
            } else {
                boolean callbackLast = !parameters.isEmpty()
                        && parameters.getLast().descriptorString().startsWith(CALLBACKS);
                if (!callbackLast) {
                    return Optional.empty();
                }
                if (parameters.size() > 1) {
                    boolean staticButNotPrivate = method.flags().has(AccessFlag.STATIC)
                            && !method.flags().has(AccessFlag.PRIVATE);
                    if (!parameters
                                    .subList(0, parameters.size() - 1)
                                    .equals(rule.longer().parameterList())
                            || staticButNotPrivate) {
                        return Optional.empty();
                    }
                    List<ClassDesc> shorter = new ArrayList<>(rule.shorter().parameterList());
                    shorter.add(parameters.getLast());
                    handler = Optional.of(MethodTypeDesc.of(ConstantDescs.CD_void, shorter));
                }
            }
            found = true;
        }
        return found ? Optional.of(handler) : Optional.empty();
    }

    private static boolean names(Annotation injector, Dropped rule) {
        String replaced = rule.name() + rule.longer().descriptorString();
        return ForeignMixinRetargets.element(injector, "target").isEmpty()
                && ForeignMixinRetargets.element(injector, "locals").isEmpty()
                && ForeignMixinRetargets.soleSelector(injector)
                        .filter(call -> call.owner() == null
                                || call.owner().equals(rule.rule().targetClass()))
                        .filter(call -> replaced.equals(call.name() + call.descriptor()))
                        .isPresent();
    }

    private static List<Annotation> withSelectors(List<Annotation> annotations, Dropped rule) {
        List<Annotation> moved = new ArrayList<>(annotations.size());
        for (Annotation annotation : annotations) {
            String type = annotation.className().stringValue();
            moved.add(
                    (type.equals(INJECT) || OTHER_INJECTORS.contains(type)) && names(annotation, rule)
                            ? withSelector(annotation, rule)
                            : annotation);
        }
        return moved;
    }

    private static Annotation withSelector(Annotation injector, Dropped rule) {
        List<AnnotationElement> elements = new ArrayList<>();
        for (AnnotationElement element : injector.elements()) {
            if (element.name().equalsString("method")) {
                AnnotationValue selector =
                        AnnotationValue.ofString(rule.name() + rule.shorter().descriptorString());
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

    /** Whether {@code method} is a {@code @Shadow} of the rule's longer form. */
    private static boolean shadows(MethodModel method, Dropped rule) {
        return method.methodName().equalsString(rule.name())
                && method.methodType().equalsString(rule.longer().descriptorString())
                && annotations(method)
                        .anyMatch(annotation -> annotation.className().equalsString(SHADOW));
    }

    private static Stream<Annotation> annotations(MethodModel method) {
        Stream<Annotation> visible = method
                .findAttribute(Attributes.runtimeVisibleAnnotations())
                .map(RuntimeVisibleAnnotationsAttribute::annotations)
                .orElse(List.of())
                .stream();
        Stream<Annotation> invisible = method
                .findAttribute(Attributes.runtimeInvisibleAnnotations())
                .map(RuntimeInvisibleAnnotationsAttribute::annotations)
                .orElse(List.of())
                .stream();
        return Stream.concat(visible, invisible);
    }

    private static Stream<InvokeInstruction> callsOf(MethodModel method, String self, List<Dropped> shadowed) {
        return method.findAttribute(Attributes.code()).stream()
                .flatMap(code -> code.elementList().stream())
                .filter(InvokeInstruction.class::isInstance)
                .map(InvokeInstruction.class::cast)
                .filter(invoke -> callOf(invoke, self, shadowed).isPresent());
    }

    private static Optional<Dropped> callOf(InvokeInstruction invoke, String self, List<Dropped> shadowed) {
        if (invoke.opcode() == Opcode.INVOKEINTERFACE
                || !invoke.owner().asInternalName().equals(self)) {
            return Optional.empty();
        }
        return shadowed.stream()
                .filter(rule -> invoke.name().equalsString(rule.name())
                        && invoke.type().equalsString(rule.longer().descriptorString()))
                .findFirst();
    }

    /** The {@code @Shadow} with the host's descriptor; Mixin does not merge its body, which only throws. */
    private static void addShadow(ClassBuilder type, MethodModel method, Dropped rule) {
        boolean hasCode = method.code().isPresent();
        type.withMethod(
                method.methodName().stringValue(),
                rule.shorter(),
                method.flags().flagsMask(),
                builder -> {
                    for (MethodElement element : method) {
                        boolean parameterBound = element instanceof MethodParametersAttribute
                                || element instanceof SignatureAttribute
                                || element instanceof RuntimeVisibleParameterAnnotationsAttribute
                                || element instanceof RuntimeInvisibleParameterAnnotationsAttribute;
                        if (!(element instanceof CodeModel) && !(element instanceof AccessFlags) && !parameterBound) {
                            builder.with(element);
                        }
                    }
                    if (hasCode) {
                        ClassDesc error = ClassDesc.of("java.lang.AssertionError");
                        builder.withCode(code -> code.new_(error)
                                .dup()
                                .invokespecial(error, ConstantDescs.INIT_NAME, ConstantDescs.MTD_void)
                                .athrow());
                    }
                });
    }

    /**
     * Adds the handler with the host's arguments, which calls {@code method} with them, the rule's value and the
     * callback.
     */
    private static void addHandler(ClassBuilder type, ClassModel mixin, MethodModel method, Moved move) {
        MethodTypeDesc descriptor = move.handler().orElseThrow();
        Dropped rule = move.rule();
        boolean isStatic = method.flags().has(AccessFlag.STATIC);
        int flags = ClassFile.ACC_PRIVATE | (isStatic ? ClassFile.ACC_STATIC : 0);
        ClassDesc owner = mixin.thisClass().asSymbol();
        String name = method.methodName().stringValue();
        List<MethodElement> annotations = new ArrayList<>();
        if (move.visible() != null) {
            annotations.add(RuntimeVisibleAnnotationsAttribute.of(move.visible()));
        }
        if (move.invisible() != null) {
            annotations.add(RuntimeInvisibleAnnotationsAttribute.of(move.invisible()));
        }
        type.withMethod(name + SUFFIX, descriptor, flags, builder -> {
            annotations.forEach(builder::with);
            builder.withCode(code -> {
                if (!isStatic) {
                    code.aload(0);
                }
                int arguments = rule.shorter().parameterCount();
                for (int pass = 0; pass < 2; pass++) {
                    for (int i = 0; i < arguments; i++) {
                        code.loadLocal(TypeKind.from(descriptor.parameterType(i)), code.parameterSlot(i));
                    }
                }
                code.invokestatic(
                        ClassDesc.ofInternalName(rule.value().owner()),
                        rule.value().name(),
                        MethodTypeDesc.ofDescriptor(rule.value().descriptor()));
                code.aload(code.parameterSlot(arguments));
                if (isStatic) {
                    code.invokestatic(owner, name, method.methodTypeSymbol());
                } else {
                    code.invokevirtual(owner, name, method.methodTypeSymbol());
                }
                code.return_();
            });
        });
    }

    private static String key(MethodModel method) {
        return method.methodName().stringValue() + method.methodType().stringValue();
    }

    /** The game's classes as the stack map generator needs them, when the default resolver does not know one. */
    private static ClassHierarchyResolver gameHierarchy(Function<String, Optional<ClassModel>> patchedClass) {
        return type -> {
            String descriptor = type.descriptorString();
            return patchedClass
                    .apply(descriptor.substring(1, descriptor.length() - 1))
                    .map(model -> model.flags().has(AccessFlag.INTERFACE)
                            ? ClassHierarchyResolver.ClassHierarchyInfo.ofInterface()
                            : ClassHierarchyResolver.ClassHierarchyInfo.ofClass(model.superclass()
                                    .map(superclass -> superclass.asSymbol())
                                    .orElse(null)))
                    .orElse(null);
        };
    }
}
