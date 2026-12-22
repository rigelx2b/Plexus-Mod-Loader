package dev.plexusmodloader.compat.bridge;

import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.Attribute;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.TypeKind;
import java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.lang.reflect.AccessFlag;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * The {@link ForeignMixinRetarget.Kind#CALL_SITE} rule (ADR-0051 133): a mixin of a method of the other loader's own
 * library class, which that loader's game calls from one place, moves to the host's game class, around the host's call
 * at that place.
 *
 * <p>The rule's {@code targetClass} is the library class, {@code replaced} the library method's name and descriptor, and
 * {@code replacement} the host's method ({@code Lowner;name(arguments)return}), {@code #}, the host's call there (in the
 * same notation), {@code #}, and a map that gives, for each of the library method's arguments, the index of the call's
 * argument with the same value. It applies only where the host's class has that method, the method makes that call once,
 * and the map gives each argument a call argument of the same type.
 *
 * <p>A mixin moves whole when its {@code @Mixin} names only the library class (with at most a {@code priority} and {@code
 * remap}), it extends {@code Object} and implements nothing, no field has a Mixin annotation, and each Mixin annotation on
 * its methods is {@code @Unique}, a {@code @Shadow} of a method the host's class declares with the same descriptor, or an
 * {@code @Inject} into the library method at {@code HEAD} (with only {@code method}, {@code at} and {@code remap}),
 * whose handler returns nothing, takes the method's arguments and a {@code CallbackInfo}, and has no
 * parameter annotations; there is at least one such {@code @Inject}. The handler may be static, as
 * Mixin wants it for a static library method (ADR-0051 161). Then {@code @Mixin} names the host's class, each
 * such handler stays as a plain method, and a new handler, a MixinExtras {@code @WrapOperation} of the host's call, gives
 * it the call's arguments by the map and a {@code CallbackInfo} that cannot be cancelled (as an {@code @Inject} at
 * {@code HEAD} without {@code cancellable}), then makes the call. Any other mixin of the class stays as written.
 */
final class ForeignMixinCallSites {

    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final String SHADOW = "Lorg/spongepowered/asm/mixin/Shadow;";
    private static final String UNIQUE = "Lorg/spongepowered/asm/mixin/Unique;";
    private static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    private static final String AT = "Lorg/spongepowered/asm/mixin/injection/At;";
    private static final String WRAP_OPERATION = "Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;";
    private static final ClassDesc OPERATION =
            ClassDesc.of("com.llamalad7.mixinextras.injector.wrapoperation.Operation");
    private static final ClassDesc CALLBACK_INFO =
            ClassDesc.of("org.spongepowered.asm.mixin.injection.callback.CallbackInfo");
    private static final String SUFFIX = "$plexusCallSite";

    private ForeignMixinCallSites() {}

    /** The parts of a {@code CALL_SITE} rule's {@code replacement}. */
    private record Site(
            String hostClass, String hostMethod, ForeignMixinRetargets.Call call, int[] map, String libraryMethod) {}

    /** {@code mixinClass} moved to the host's class by one of the rules, or {@code mixinClass} itself when none moves. */
    static byte[] apply(
            byte[] mixinClass, List<ForeignMixinRetarget> rules, Function<String, Optional<ClassModel>> patchedClass) {
        for (ForeignMixinRetarget rule : rules) {
            if (rule.kind() != ForeignMixinRetarget.Kind.CALL_SITE) {
                continue;
            }
            Optional<Site> site = site(rule, patchedClass);
            if (site.isEmpty()) {
                continue;
            }
            ClassModel mixin = ClassFile.of().parse(mixinClass);
            Optional<ClassModel> host = patchedClass.apply(site.get().hostClass());
            Optional<Set<String>> handlers = host.flatMap(model -> handlers(mixin, rule, site.get(), model));
            if (handlers.isPresent()) {
                return move(mixin, site.get(), handlers.get());
            }
        }
        return mixinClass;
    }

    /** The rule's parts, when the host's class has the method, it makes the call once and the map fits. */
    private static Optional<Site> site(ForeignMixinRetarget rule, Function<String, Optional<ClassModel>> patchedClass) {
        String[] parts = rule.replacement().split("#", -1);
        if (parts.length != 3) {
            return Optional.empty();
        }
        Optional<ForeignMixinRetargets.Call> hostMethod = ForeignMixinRetargets.Call.parse(parts[0]);
        Optional<ForeignMixinRetargets.Call> call = ForeignMixinRetargets.Call.parse(parts[1]);
        int parenthesis = rule.replaced().indexOf('(');
        if (hostMethod.isEmpty() || call.isEmpty() || parenthesis <= 0) {
            return Optional.empty();
        }
        MethodTypeDesc library;
        MethodTypeDesc called;
        int[] map;
        try {
            library = MethodTypeDesc.ofDescriptor(rule.replaced().substring(parenthesis));
            called = MethodTypeDesc.ofDescriptor(call.get().descriptor());
            map = java.util.Arrays.stream(parts[2].split(",", -1))
                    .mapToInt(Integer::parseInt)
                    .toArray();
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        if (!library.returnType().equals(ConstantDescs.CD_void) || map.length != library.parameterCount()) {
            return Optional.empty();
        }
        for (int i = 0; i < map.length; i++) {
            if (map[i] < 0
                    || map[i] >= called.parameterCount()
                    || !called.parameterType(map[i]).equals(library.parameterType(i))) {
                return Optional.empty();
            }
        }
        String name = hostMethod.get().name() + hostMethod.get().descriptor();
        Optional<MethodModel> method = patchedClass
                .apply(hostMethod.get().owner())
                .flatMap(model -> model.methods().stream()
                        .filter(found -> (found.methodName().stringValue()
                                        + found.methodType().stringValue())
                                .equals(name))
                        .findFirst());
        if (method.isEmpty() || method.get().flags().has(AccessFlag.STATIC)) {
            return Optional.empty();
        }
        long calls = ForeignMixinRetargets.invokes(method.get()).stream()
                .filter(call.get()::matches)
                .count();
        if (calls != 1) {
            return Optional.empty();
        }
        return Optional.of(new Site(hostMethod.get().owner(), name, call.get(), map, rule.replaced()));
    }

    /**
     * The names and descriptors of the mixin's handlers that move, or empty when the mixin does not move whole (see the
     * class comment).
     */
    private static Optional<Set<String>> handlers(
            ClassModel mixin, ForeignMixinRetarget rule, Site site, ClassModel host) {
        if (!mixin.superclass()
                        .map(type -> type.asInternalName().equals("java/lang/Object"))
                        .orElse(false)
                || !mixin.interfaces().isEmpty()
                || !mixinNamesOnly(mixin, rule.targetClass())) {
            return Optional.empty();
        }
        for (FieldModel field : mixin.fields()) {
            if (annotations(field.attributes()).stream().anyMatch(ForeignMixinCallSites::mixinAnnotation)) {
                return Optional.empty();
            }
        }
        Set<String> handlers = new HashSet<>();
        for (MethodModel method : mixin.methods()) {
            for (Annotation annotation : annotations(method.attributes())) {
                if (!mixinAnnotation(annotation) || annotation.className().equalsString(UNIQUE)) {
                    continue;
                }
                if (annotation.className().equalsString(SHADOW)) {
                    if (!annotation.elements().isEmpty() || !declares(host, method)) {
                        return Optional.empty();
                    }
                } else if (annotation.className().equalsString(INJECT) && movesAtHead(annotation, rule, method)) {
                    handlers.add(method.methodName().stringValue()
                            + method.methodType().stringValue());
                } else {
                    return Optional.empty();
                }
            }
        }
        return handlers.isEmpty() ? Optional.empty() : Optional.of(handlers);
    }

    /** Whether the class's {@code @Mixin} names only {@code library} as a class, with at most a priority and remap. */
    private static boolean mixinNamesOnly(ClassModel mixin, String library) {
        List<Annotation> mixins = annotations(mixin.attributes()).stream()
                .filter(annotation -> annotation.className().equalsString(MIXIN))
                .toList();
        if (mixins.size() != 1) {
            return false;
        }
        Annotation annotation = mixins.getFirst();
        if (!annotation.elements().stream()
                .allMatch(element -> Set.of("value", "priority", "remap")
                        .contains(element.name().stringValue()))) {
            return false;
        }
        List<AnnotationValue> values = ForeignMixinRetargets.element(annotation, "value")
                .map(ForeignMixinRetargets::values)
                .orElse(List.of());
        return values.size() == 1
                && values.getFirst() instanceof AnnotationValue.OfClass type
                && type.className().equalsString("L" + library + ";");
    }

    /** Whether {@code host} declares a method with {@code method}'s name, descriptor and {@code static}-ness. */
    private static boolean declares(ClassModel host, MethodModel method) {
        return host.methods().stream()
                .anyMatch(found -> found.methodName()
                                .equalsString(method.methodName().stringValue())
                        && found.methodType().equalsString(method.methodType().stringValue())
                        && found.flags().has(AccessFlag.STATIC)
                                == method.flags().has(AccessFlag.STATIC));
    }

    /** Whether {@code inject} is an {@code @Inject} into the library method at {@code HEAD} that this rule moves. */
    private static boolean movesAtHead(Annotation inject, ForeignMixinRetarget rule, MethodModel handler) {
        if (!inject.elements().stream()
                .allMatch(element ->
                        Set.of("method", "at", "remap").contains(element.name().stringValue()))) {
            return false;
        }
        List<AnnotationValue> selectors = ForeignMixinRetargets.element(inject, "method")
                .map(ForeignMixinRetargets::values)
                .orElse(List.of());
        boolean selects = selectors.size() == 1
                && (ForeignMixinRetargets.isString(selectors.getFirst(), rule.replaced())
                        || ForeignMixinRetargets.isString(selectors.getFirst(), rule.method()));
        List<AnnotationValue> points = ForeignMixinRetargets.element(inject, "at")
                .map(ForeignMixinRetargets::values)
                .orElse(List.of());
        boolean head = points.size() == 1
                && points.getFirst() instanceof AnnotationValue.OfAnnotation at
                && at.annotation().elements().stream()
                        .allMatch(element ->
                                Set.of("value", "remap").contains(element.name().stringValue()))
                && ForeignMixinRetargets.element(at.annotation(), "value")
                        .filter(value -> value instanceof AnnotationValue.OfString text
                                && text.stringValue().equals("HEAD"))
                        .isPresent();
        MethodTypeDesc library = MethodTypeDesc.ofDescriptor(
                rule.replaced().substring(rule.replaced().indexOf('(')));
        List<ClassDesc> expected = new ArrayList<>(library.parameterList());
        expected.add(CALLBACK_INFO);
        MethodTypeDesc type = handler.methodTypeSymbol();
        return selects
                && head
                && type.returnType().equals(ConstantDescs.CD_void)
                && type.parameterList().equals(expected)
                && handler.findAttribute(Attributes.runtimeVisibleParameterAnnotations())
                        .isEmpty()
                && handler.findAttribute(Attributes.runtimeInvisibleParameterAnnotations())
                        .isEmpty();
    }

    /** The mixin with {@code @Mixin} naming the host's class and a {@code @WrapOperation} handler for each handler. */
    private static byte[] move(ClassModel mixin, Site site, Set<String> handlers) {
        return ClassFile.of().transformClass(mixin, (type, element) -> {
            if (element instanceof RuntimeInvisibleAnnotationsAttribute invisible) {
                type.with(RuntimeInvisibleAnnotationsAttribute.of(retargeted(invisible.annotations(), site)));
            } else if (element instanceof RuntimeVisibleAnnotationsAttribute visible) {
                type.with(RuntimeVisibleAnnotationsAttribute.of(retargeted(visible.annotations(), site)));
            } else if (element instanceof MethodModel method
                    && handlers.contains(method.methodName().stringValue()
                            + method.methodType().stringValue())) {
                type.transformMethod(method, (builder, part) -> {
                    if (part instanceof RuntimeVisibleAnnotationsAttribute visible) {
                        builder.with(RuntimeVisibleAnnotationsAttribute.of(withoutInject(visible.annotations())));
                    } else if (part instanceof RuntimeInvisibleAnnotationsAttribute invisible) {
                        builder.with(RuntimeInvisibleAnnotationsAttribute.of(withoutInject(invisible.annotations())));
                    } else {
                        builder.with(part);
                    }
                });
                addWrapper(type, mixin, method, site);
            } else {
                type.with(element);
            }
        });
    }

    private static List<Annotation> retargeted(List<Annotation> annotations, Site site) {
        List<Annotation> result = new ArrayList<>();
        for (Annotation annotation : annotations) {
            if (!annotation.className().equalsString(MIXIN)) {
                result.add(annotation);
                continue;
            }
            List<AnnotationElement> elements = new ArrayList<>();
            for (AnnotationElement element : annotation.elements()) {
                elements.add(
                        element.name().equalsString("value")
                                ? AnnotationElement.of(
                                        "value",
                                        AnnotationValue.ofArray(
                                                AnnotationValue.ofClass(ClassDesc.ofInternalName(site.hostClass()))))
                                : element);
            }
            result.add(Annotation.of(annotation.className(), elements));
        }
        return result;
    }

    private static List<Annotation> withoutInject(List<Annotation> annotations) {
        return annotations.stream()
                .filter(annotation -> !annotation.className().equalsString(INJECT))
                .toList();
    }

    /**
     * Adds the {@code @WrapOperation} handler: it calls {@code method} with the call's arguments by the map and a new
     * {@code CallbackInfo}, then makes the call with all its arguments and returns what it returns.
     */
    private static void addWrapper(
            java.lang.classfile.ClassBuilder type, ClassModel mixin, MethodModel method, Site site) {
        MethodTypeDesc called = MethodTypeDesc.ofDescriptor(site.call().descriptor());
        List<ClassDesc> parameters = new ArrayList<>(called.parameterList());
        parameters.add(OPERATION);
        MethodTypeDesc descriptor = MethodTypeDesc.of(called.returnType(), parameters);
        Annotation wrap = Annotation.of(
                ClassDesc.ofDescriptor(WRAP_OPERATION),
                AnnotationElement.of("method", AnnotationValue.ofArray(AnnotationValue.ofString(site.hostMethod()))),
                AnnotationElement.of(
                        "at",
                        AnnotationValue.ofArray(AnnotationValue.ofAnnotation(Annotation.of(
                                ClassDesc.ofDescriptor(AT),
                                AnnotationElement.ofString("value", "INVOKE"),
                                AnnotationElement.ofString(
                                        "target",
                                        "L" + site.call().owner() + ";"
                                                + site.call().name()
                                                + site.call().descriptor()))))));
        String name = method.methodName().stringValue();
        type.withMethod(name + SUFFIX, descriptor, ClassFile.ACC_PRIVATE, builder -> {
            builder.with(RuntimeVisibleAnnotationsAttribute.of(wrap));
            boolean isStatic = method.flags().has(AccessFlag.STATIC);
            builder.withCode(code -> {
                if (!isStatic) {
                    code.aload(0);
                }
                for (int source : site.map()) {
                    code.loadLocal(TypeKind.from(called.parameterType(source)), code.parameterSlot(source));
                }
                code.new_(CALLBACK_INFO);
                code.dup();
                code.ldc(site.libraryMethod().substring(0, site.libraryMethod().indexOf('(')));
                code.iconst_0();
                code.invokespecial(
                        CALLBACK_INFO,
                        ConstantDescs.INIT_NAME,
                        MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_String, ConstantDescs.CD_boolean));
                if (isStatic) {
                    code.invokestatic(mixin.thisClass().asSymbol(), name, method.methodTypeSymbol());
                } else {
                    code.invokevirtual(mixin.thisClass().asSymbol(), name, method.methodTypeSymbol());
                }
                int operation = code.parameterSlot(called.parameterCount());
                code.aload(operation);
                code.loadConstant(called.parameterCount());
                code.anewarray(ConstantDescs.CD_Object);
                for (int i = 0; i < called.parameterCount(); i++) {
                    ClassDesc parameter = called.parameterType(i);
                    code.dup();
                    code.loadConstant(i);
                    code.loadLocal(TypeKind.from(parameter), code.parameterSlot(i));
                    box(code, parameter);
                    code.aastore();
                }
                code.invokeinterface(
                        OPERATION,
                        "call",
                        MethodTypeDesc.of(ConstantDescs.CD_Object, ConstantDescs.CD_Object.arrayType()));
                ClassDesc result = called.returnType();
                if (result.equals(ConstantDescs.CD_void)) {
                    code.pop();
                    code.return_();
                } else if (result.isPrimitive()) {
                    ClassDesc boxed = boxed(result);
                    code.checkcast(boxed);
                    code.invokevirtual(boxed, result.displayName() + "Value", MethodTypeDesc.of(result));
                    code.return_(TypeKind.from(result));
                } else {
                    code.checkcast(result);
                    code.areturn();
                }
            });
        });
    }

    private static void box(java.lang.classfile.CodeBuilder code, ClassDesc type) {
        if (type.isPrimitive()) {
            ClassDesc boxed = boxed(type);
            code.invokestatic(boxed, "valueOf", MethodTypeDesc.of(boxed, type));
        }
    }

    private static ClassDesc boxed(ClassDesc primitive) {
        return switch (primitive.descriptorString()) {
            case "Z" -> ConstantDescs.CD_Boolean;
            case "B" -> ConstantDescs.CD_Byte;
            case "C" -> ConstantDescs.CD_Character;
            case "S" -> ConstantDescs.CD_Short;
            case "I" -> ConstantDescs.CD_Integer;
            case "J" -> ConstantDescs.CD_Long;
            case "F" -> ConstantDescs.CD_Float;
            case "D" -> ConstantDescs.CD_Double;
            default -> throw new IllegalArgumentException(primitive.descriptorString());
        };
    }

    private static boolean mixinAnnotation(Annotation annotation) {
        String type = annotation.className().stringValue();
        return type.startsWith("Lorg/spongepowered/") || type.startsWith("Lcom/llamalad7/mixinextras/");
    }

    private static List<Annotation> annotations(List<Attribute<?>> attributes) {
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
}
