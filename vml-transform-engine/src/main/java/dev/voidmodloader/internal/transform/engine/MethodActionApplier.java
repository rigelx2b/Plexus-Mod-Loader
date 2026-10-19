package dev.voidmodloader.internal.transform.engine;

import dev.voidmodloader.internal.transform.InjectStaticCallAtHead;
import dev.voidmodloader.internal.transform.MethodTransformAction;
import dev.voidmodloader.internal.transform.ReplaceConstantReturnWithStaticCall;
import dev.voidmodloader.internal.transform.ReplaceReturnedStringConstant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * Checks preconditions of and applies each {@link MethodTransformAction} to an ASM method node.
 * No action changes local variable types or leaves values on the operand stack across existing
 * instructions, so existing stack map frames stay valid without recomputation (ADR-0004); actions
 * that push values raise {@code maxStack} themselves.
 */
final class MethodActionApplier {

    private static final String OBJECT_HOOK_DESCRIPTOR = "(Ljava/lang/Object;)V";

    private MethodActionApplier() {}

    /** Returns why {@code action} cannot be applied to {@code method}, or empty when it can. */
    static Optional<String> checkPrecondition(MethodTransformAction action, MethodNode method) {
        return switch (action) {
            case ReplaceReturnedStringConstant replace -> checkConstantReturn(replace.expectedConstant(), method);
            case ReplaceConstantReturnWithStaticCall redirect ->
                checkConstantReturn(redirect.expectedConstant(), method);
            case InjectStaticCallAtHead inject -> checkHeadInjection(method);
        };
    }

    /** Applies {@code action}; callers must have checked the precondition on the same bytes. */
    static void apply(MethodTransformAction action, MethodNode method) {
        switch (action) {
            case ReplaceReturnedStringConstant replace -> firstConstant(method).cst = replace.replacementConstant();
            case ReplaceConstantReturnWithStaticCall redirect -> {
                String hookDescriptor = Type.getMethodDescriptor(Type.getReturnType(method.desc));
                method.instructions.set(
                        firstConstant(method),
                        new MethodInsnNode(
                                Opcodes.INVOKESTATIC,
                                redirect.hookOwnerInternalName(),
                                redirect.hookMethodName(),
                                hookDescriptor,
                                false));
            }
            case InjectStaticCallAtHead inject -> {
                InsnList call = new InsnList();
                call.add(new VarInsnNode(Opcodes.ALOAD, 0));
                call.add(new MethodInsnNode(
                        Opcodes.INVOKESTATIC,
                        inject.hookOwnerInternalName(),
                        inject.hookMethodName(),
                        OBJECT_HOOK_DESCRIPTOR,
                        false));
                method.instructions.insert(call);
                method.maxStack = Math.max(method.maxStack, 1);
            }
        }
    }

    private static Optional<String> checkHeadInjection(MethodNode method) {
        if ((method.access & Opcodes.ACC_STATIC) != 0) {
            return Optional.of("head injection passes 'this', but the method is static");
        }
        if ((method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) {
            return Optional.of("the method has no body (abstract or native)");
        }
        if (method.name.equals("<init>") || method.name.equals("<clinit>")) {
            return Optional.of("head injection into constructors and class initialisers is not allowed");
        }
        return Optional.empty();
    }

    private static Optional<String> checkConstantReturn(String expectedConstant, MethodNode method) {
        List<AbstractInsnNode> instructions = realInstructions(method);
        boolean shapeMatches = instructions.size() == 2
                && instructions.get(0) instanceof LdcInsnNode
                && instructions.get(1).getOpcode() == Opcodes.ARETURN;
        if (!shapeMatches) {
            return Optional.of("expected body 'LDC \"" + expectedConstant + "\"; ARETURN' but found "
                    + instructions.size() + " instruction(s) with a different shape");
        }
        Object constant = ((LdcInsnNode) instructions.get(0)).cst;
        if (!expectedConstant.equals(constant)) {
            return Optional.of("expected constant \"" + expectedConstant + "\" but found " + constant);
        }
        return Optional.empty();
    }

    private static LdcInsnNode firstConstant(MethodNode method) {
        return (LdcInsnNode) realInstructions(method).getFirst();
    }

    /** Instructions without labels, line numbers, and frames. */
    private static List<AbstractInsnNode> realInstructions(MethodNode method) {
        List<AbstractInsnNode> real = new ArrayList<>();
        for (AbstractInsnNode instruction : method.instructions) {
            if (instruction.getOpcode() >= 0) {
                real.add(instruction);
            }
        }
        return real;
    }
}
