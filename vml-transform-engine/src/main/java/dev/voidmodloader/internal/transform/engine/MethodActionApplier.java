package dev.voidmodloader.internal.transform.engine;

import dev.voidmodloader.internal.transform.MethodTransformAction;
import dev.voidmodloader.internal.transform.ReplaceConstantReturnWithStaticCall;
import dev.voidmodloader.internal.transform.ReplaceReturnedStringConstant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Checks preconditions of and applies each {@link MethodTransformAction} to an ASM method node.
 * Every action keeps the operand stack depth at one value, so frames and max stack stay valid
 * without recomputation (ADR-0004).
 */
final class MethodActionApplier {

    private MethodActionApplier() {}

    /** Returns why {@code action} cannot be applied to {@code method}, or empty when it can. */
    static Optional<String> checkPrecondition(MethodTransformAction action, MethodNode method) {
        return switch (action) {
            case ReplaceReturnedStringConstant replace -> checkConstantReturn(replace.expectedConstant(), method);
            case ReplaceConstantReturnWithStaticCall redirect ->
                checkConstantReturn(redirect.expectedConstant(), method);
        };
    }

    /** Applies {@code action}; callers must have checked the precondition on the same bytes. */
    static void apply(MethodTransformAction action, MethodNode method) {
        LdcInsnNode constant = (LdcInsnNode) realInstructions(method).getFirst();
        switch (action) {
            case ReplaceReturnedStringConstant replace -> constant.cst = replace.replacementConstant();
            case ReplaceConstantReturnWithStaticCall redirect -> {
                String hookDescriptor = Type.getMethodDescriptor(Type.getReturnType(method.desc));
                method.instructions.set(
                        constant,
                        new MethodInsnNode(
                                Opcodes.INVOKESTATIC,
                                redirect.hookOwnerInternalName(),
                                redirect.hookMethodName(),
                                hookDescriptor,
                                false));
            }
        }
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
