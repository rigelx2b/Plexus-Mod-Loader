package dev.plexusmodloader.compat.bridge;

import java.lang.classfile.Annotation;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassHierarchyResolver;
import java.lang.classfile.ClassModel;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.MethodTransform;
import java.lang.classfile.Opcode;
import java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.lang.reflect.AccessFlag;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * The {@link ForeignMixinRetarget.Kind#MISSING_FIELD} rules (ADR-0051 97): a mixin's {@code @Shadow} of a field the
 * host's class does not have.
 *
 * <p>A rule applies when the patched {@code targetClass} has no field named the rule's {@code method}, and its {@code
 * replacement} is a static method taking an {@code Object} and returning the field's type. A field of the mixin class
 * moves when it has that name and descriptor, is private and not static, has {@code @Shadow} (visible or invisible),
 * and the class only reads it ({@code getfield} on the mixin class itself). Then the field goes away and each such
 * {@code getfield} becomes an {@code invokestatic} of the replacement, which takes the same object off the stack and
 * leaves a value of the same type. A field the mixin writes stays as written, and the host's Mixin reports it.
 */
final class ForeignMixinMissingFields {

    private static final String SHADOW = "Lorg/spongepowered/asm/mixin/Shadow;";

    private ForeignMixinMissingFields() {}

    /** {@code mixinClass} with the fields the rules move rewritten, or {@code mixinClass} itself when none moves. */
    static byte[] apply(
            byte[] mixinClass, List<ForeignMixinRetarget> rules, Function<String, Optional<ClassModel>> patchedClass) {
        List<ForeignMixinRetarget> missing = rules.stream()
                .filter(rule -> rule.kind() == ForeignMixinRetarget.Kind.MISSING_FIELD)
                .filter(rule -> hostLacksTheField(rule, patchedClass))
                .toList();
        if (missing.isEmpty()) {
            return mixinClass;
        }
        ClassModel mixin = ClassFile.of().parse(mixinClass);
        String self = mixin.thisClass().asInternalName();
        List<ForeignMixinRetarget> moved = missing.stream()
                .filter(rule -> mixin.fields().stream().anyMatch(field -> shadows(field, rule)))
                .filter(rule -> onlyRead(mixin, self, rule))
                .toList();
        if (moved.isEmpty()) {
            return mixinClass;
        }
        ClassFile files = ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(
                ClassHierarchyResolver.defaultResolver().orElse(gameHierarchy(patchedClass))));
        return files.transformClass(mixin, (type, element) -> {
            if (element instanceof FieldModel field && moved.stream().anyMatch(rule -> shadows(field, rule))) {
                return;
            }
            if (element instanceof MethodModel method
                    && reads(method).anyMatch(read -> rule(moved, self, read).isPresent())) {
                type.transformMethod(method, MethodTransform.transformingCode((code, part) -> {
                    Optional<ForeignMixinRetarget> rule =
                            part instanceof FieldInstruction read ? rule(moved, self, read) : Optional.empty();
                    if (rule.isPresent()) {
                        ForeignMixinRetargets.Call call = ForeignMixinRetargets.Call.parse(
                                        rule.get().replacement())
                                .orElseThrow();
                        code.invokestatic(
                                ClassDesc.ofInternalName(call.owner()),
                                call.name(),
                                MethodTypeDesc.ofDescriptor(call.descriptor()));
                    } else {
                        code.with(part);
                    }
                }));
            } else {
                type.with(element);
            }
        });
    }

    private static boolean hostLacksTheField(
            ForeignMixinRetarget rule, Function<String, Optional<ClassModel>> patchedClass) {
        Optional<ForeignMixinRetargets.Call> getter = ForeignMixinRetargets.Call.parse(rule.replacement());
        Optional<ClassModel> target = patchedClass.apply(rule.targetClass());
        return getter.isPresent()
                && getter.get().descriptor().equals("(Ljava/lang/Object;)" + rule.replaced())
                && target.isPresent()
                && target.get().fields().stream()
                        .noneMatch(field -> field.fieldName().equalsString(rule.method()));
    }

    private static boolean shadows(FieldModel field, ForeignMixinRetarget rule) {
        return field.fieldName().equalsString(rule.method())
                && field.fieldType().equalsString(rule.replaced())
                && field.flags().has(AccessFlag.PRIVATE)
                && !field.flags().has(AccessFlag.STATIC)
                && annotations(field)
                        .anyMatch(annotation -> annotation.className().equalsString(SHADOW));
    }

    private static Stream<Annotation> annotations(FieldModel field) {
        Stream<Annotation> visible = field
                .findAttribute(Attributes.runtimeVisibleAnnotations())
                .map(RuntimeVisibleAnnotationsAttribute::annotations)
                .orElse(List.of())
                .stream();
        Stream<Annotation> invisible = field
                .findAttribute(Attributes.runtimeInvisibleAnnotations())
                .map(RuntimeInvisibleAnnotationsAttribute::annotations)
                .orElse(List.of())
                .stream();
        return Stream.concat(visible, invisible);
    }

    /** Whether every instruction of the mixin class that names the rule's field is a {@code getfield} on the class. */
    private static boolean onlyRead(ClassModel mixin, String self, ForeignMixinRetarget rule) {
        return mixin.methods().stream()
                .flatMap(ForeignMixinMissingFields::fieldInstructions)
                .filter(access -> access.owner().asInternalName().equals(self)
                        && access.name().equalsString(rule.method()))
                .allMatch(access ->
                        access.opcode() == Opcode.GETFIELD && access.type().equalsString(rule.replaced()));
    }

    private static Stream<FieldInstruction> reads(MethodModel method) {
        return fieldInstructions(method).filter(access -> access.opcode() == Opcode.GETFIELD);
    }

    private static Stream<FieldInstruction> fieldInstructions(MethodModel method) {
        return method.findAttribute(Attributes.code()).stream()
                .flatMap(code -> code.elementList().stream())
                .filter(FieldInstruction.class::isInstance)
                .map(FieldInstruction.class::cast);
    }

    private static Optional<ForeignMixinRetarget> rule(
            List<ForeignMixinRetarget> moved, String self, FieldInstruction read) {
        if (read.opcode() != Opcode.GETFIELD || !read.owner().asInternalName().equals(self)) {
            return Optional.empty();
        }
        return moved.stream()
                .filter(rule ->
                        read.name().equalsString(rule.method()) && read.type().equalsString(rule.replaced()))
                .findFirst();
    }

    /** The game's classes as the stack map generator needs them, when the default resolver does not know one. */
    private static ClassHierarchyResolver gameHierarchy(Function<String, Optional<ClassModel>> patchedClass) {
        return type -> patchedClass
                .apply(internalName(type))
                .map(model -> model.flags().has(AccessFlag.INTERFACE)
                        ? ClassHierarchyResolver.ClassHierarchyInfo.ofInterface()
                        : ClassHierarchyResolver.ClassHierarchyInfo.ofClass(model.superclass()
                                .map(superclass -> superclass.asSymbol())
                                .orElse(null)))
                .orElse(null);
    }

    private static String internalName(ClassDesc type) {
        String descriptor = type.descriptorString();
        return descriptor.substring(1, descriptor.length() - 1);
    }
}
