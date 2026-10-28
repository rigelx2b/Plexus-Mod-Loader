package dev.polymodloader.compat.fabric.mixin;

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
import java.util.List;
import java.util.Optional;

/**
 * A {@code @WrapOperation} of an instance call that the host's patch replaced, at the same place, with another call on
 * the same receiver type with as many reference arguments and the same result ({@link
 * dev.polymodloader.compat.bridge.InjectionPointReplacement.Placement#SAME_PLACE}): MinecraftForge's {@code
 * ItemStack.canPerformAction(ToolActions.FISHING_ROD_CAST)} for vanilla's {@code ItemStack.is(Items.FISHING_ROD)} in
 * {@code FishingHook.shouldStopFishing}, which Fabric API's {@code allowModdedRods} wraps to let fishing rod items of
 * other mods keep the hook.
 *
 * <p>The bridge ({@link #bridgeMethod}) wraps the host's call: it makes it, then calls the handler with the receiver,
 * the host's arguments in place of vanilla's (each fits the handler's parameter type) and a {@link PrecomputedCall}
 * that returns the host's result, and returns what the handler returns. The handler thus decides as written, with the
 * host's answer where it asked the game's. It fits only a handler whose parameters after the receiver accept the host's
 * arguments: {@code Object} or the same type ({@link #fits}).
 *
 * <p>Thread: any; no state.
 */
final class HostReplacedCalls {

    static final String PREFIX = "poly$hostCall$";

    private static final String WRAP_OPERATION = "Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;";
    private static final String AT = "Lorg/spongepowered/asm/mixin/injection/At;";
    private static final ClassDesc OPERATION =
            ClassDesc.ofDescriptor("Lcom/llamalad7/mixinextras/injector/wrapoperation/Operation;");
    private static final ClassDesc PRECOMPUTED_CALL = ClassDesc.of(PrecomputedCall.class.getName());

    private HostReplacedCalls() {}

    /** A call in Mixin's notation {@code Lowner;name(arguments)result}. */
    record Call(String owner, String name, MethodTypeDesc type) {
        static Optional<Call> parse(String target) {
            int end = target.indexOf(';');
            int open = target.indexOf('(');
            if (!target.startsWith("L") || end < 0 || open < end) {
                return Optional.empty();
            }
            try {
                return Optional.of(new Call(
                        target.substring(0, end + 1),
                        target.substring(end + 1, open),
                        MethodTypeDesc.ofDescriptor(target.substring(open))));
            } catch (IllegalArgumentException e) {
                return Optional.empty();
            }
        }
    }

    /**
     * Whether a {@code @WrapOperation} handler {@code handler} of the instance call {@code replaced} can run through
     * the bridge at {@code replacement}: both on the same owner with the same result and as many arguments, all of
     * them references, the handler taking the receiver, one parameter per argument that accepts the host's argument
     * ({@code Object} or its type), and the {@code Operation}.
     */
    static boolean fits(MethodModel handler, String type, String replaced, String replacement) {
        if (!type.equals(WRAP_OPERATION)) {
            return false;
        }
        Optional<Call> vanilla = Call.parse(replaced);
        Optional<Call> host = Call.parse(replacement);
        if (vanilla.isEmpty()
                || host.isEmpty()
                || !vanilla.get().owner().equals(host.get().owner())) {
            return false;
        }
        MethodTypeDesc vanillaType = vanilla.get().type();
        MethodTypeDesc hostType = host.get().type();
        if (!vanillaType.returnType().equals(hostType.returnType())
                || vanillaType.parameterCount() != hostType.parameterCount()) {
            return false;
        }
        MethodTypeDesc handlerType = handler.methodTypeSymbol();
        int arguments = hostType.parameterCount();
        if (handlerType.parameterCount() != arguments + 2
                || !handlerType.returnType().equals(hostType.returnType())
                || !handlerType
                        .parameterType(0)
                        .descriptorString()
                        .equals(vanilla.get().owner())
                || !handlerType.parameterType(arguments + 1).equals(OPERATION)) {
            return false;
        }
        for (int index = 0; index < arguments; index++) {
            ClassDesc hostArgument = hostType.parameterType(index);
            ClassDesc parameter = handlerType.parameterType(index + 1);
            if (hostArgument.isPrimitive()
                    || vanillaType.parameterType(index).isPrimitive()
                    || !(parameter.equals(ConstantDescs.CD_Object) || parameter.equals(hostArgument))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Adds the bridge of {@code handler} to {@code mixin}: {@code wrapOperation} (the handler's) at {@code replacement}
     * in place of {@code replaced}, taking the receiver, the host's arguments and the {@code Operation}. The handler
     * stays as a plain method.
     */
    static void bridgeMethod(
            ClassBuilder builder,
            ClassModel mixin,
            MethodModel handler,
            Annotation wrapOperation,
            String replaced,
            String replacement) {
        MethodTypeDesc hostType = Call.parse(replacement).orElseThrow().type();
        MethodTypeDesc handlerType = handler.methodTypeSymbol();
        List<ClassDesc> parameters = new ArrayList<>();
        parameters.add(handlerType.parameterType(0));
        parameters.addAll(hostType.parameterList());
        parameters.add(OPERATION);
        MethodTypeDesc bridgeType = MethodTypeDesc.of(handlerType.returnType(), parameters);
        int flags = handler.flags().flagsMask();
        boolean isStatic = (flags & ClassFile.ACC_STATIC) != 0;
        boolean isInterface = mixin.flags().has(AccessFlag.INTERFACE);
        ClassDesc owner = mixin.thisClass().asSymbol();
        String name = handler.methodName().stringValue();
        int arguments = hostType.parameterCount();
        builder.withMethod(PREFIX + name, bridgeType, flags, method -> {
            method.with(RuntimeVisibleAnnotationsAttribute.of(retargeted(wrapOperation, replaced, replacement)));
            handler.findAttribute(Attributes.runtimeInvisibleParameterAnnotations())
                    .ifPresent(method::with);
            method.withCode(code -> {
                int first = isStatic ? 0 : 1;
                int operation = first + 1 + arguments;
                int result = code.allocateLocal(TypeKind.REFERENCE);
                // The host's call, once: the receiver and the host's arguments.
                code.aload(operation);
                code.loadConstant(arguments + 1);
                code.anewarray(ConstantDescs.CD_Object);
                for (int index = 0; index <= arguments; index++) {
                    code.dup();
                    code.loadConstant(index);
                    code.aload(first + index);
                    code.aastore();
                }
                code.invokeinterface(
                        OPERATION,
                        "call",
                        MethodTypeDesc.of(ConstantDescs.CD_Object, ConstantDescs.CD_Object.arrayType()));
                code.astore(result);
                // The handler with the host's arguments and that result.
                if (!isStatic) {
                    code.aload(0);
                }
                for (int index = 0; index <= arguments; index++) {
                    code.aload(first + index);
                }
                code.new_(PRECOMPUTED_CALL);
                code.dup();
                code.aload(result);
                code.invokespecial(
                        PRECOMPUTED_CALL,
                        ConstantDescs.INIT_NAME,
                        MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_Object));
                if (isStatic) {
                    code.invokestatic(owner, name, handlerType, isInterface);
                } else {
                    code.invokespecial(owner, name, handlerType, isInterface);
                }
                code.return_(TypeKind.from(handlerType.returnType()));
            });
        });
    }

    /** {@code annotation} with its {@code @At} targets {@code replaced} naming {@code replacement}. */
    private static Annotation retargeted(Annotation annotation, String replaced, String replacement) {
        List<AnnotationElement> elements = new ArrayList<>();
        for (AnnotationElement element : annotation.elements()) {
            elements.add(AnnotationElement.of(
                    element.name().stringValue(), retargeted(element.value(), replaced, replacement)));
        }
        return Annotation.of(annotation.classSymbol(), elements);
    }

    private static AnnotationValue retargeted(AnnotationValue value, String replaced, String replacement) {
        if (value instanceof AnnotationValue.OfArray array) {
            return AnnotationValue.ofArray(array.values().stream()
                    .map(item -> retargeted(item, replaced, replacement))
                    .toList());
        }
        if (value instanceof AnnotationValue.OfAnnotation nested
                && nested.annotation().className().equalsString(AT)) {
            List<AnnotationElement> elements = new ArrayList<>();
            for (AnnotationElement element : nested.annotation().elements()) {
                if (element.name().equalsString("target")
                        && element.value() instanceof AnnotationValue.OfString target
                        && target.stringValue().equals(replaced)) {
                    elements.add(AnnotationElement.ofString("target", replacement));
                } else {
                    elements.add(element);
                }
            }
            return AnnotationValue.ofAnnotation(
                    Annotation.of(nested.annotation().classSymbol(), elements));
        }
        return value;
    }
}
