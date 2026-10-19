package dev.voidmodloader.internal.transform.engine;

import dev.voidmodloader.internal.transform.MethodTransformAction;
import dev.voidmodloader.internal.transform.ReplaceReturnedStringConstant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodNode;

/** Checks preconditions of and applies each {@link MethodTransformAction} to an ASM method node. */
final class MethodActionApplier {

    private MethodActionApplier() {}

    /** Returns why {@code action} cannot be applied to {@code method}, or empty when it can. */
    static Optional<String> checkPrecondition(MethodTransformAction action, MethodNode method) {
        return switch (action) {
            case ReplaceReturnedStringConstant replace -> checkConstantReturn(replace, method);
        };
    }

    /** Applies {@code action}; callers must have checked the precondition on the same bytes. */
    static void apply(MethodTransformAction action, MethodNode method) {
        switch (action) {
            case ReplaceReturnedStringConstant replace -> {
                LdcInsnNode constant = (LdcInsnNode) realInstructions(method).getFirst();
                constant.cst = replace.replacementConstant();
            }
        }
    }

    private static Optional<String> checkConstantReturn(ReplaceReturnedStringConstant action, MethodNode method) {
        List<AbstractInsnNode> instructions = realInstructions(method);
        boolean shapeMatches = instructions.size() == 2
                && instructions.get(0) instanceof LdcInsnNode
                && instructions.get(1).getOpcode() == Opcodes.ARETURN;
        if (!shapeMatches) {
            return Optional.of("expected body 'LDC \"" + action.expectedConstant() + "\"; ARETURN' but found "
                    + instructions.size() + " instruction(s) with a different shape");
        }
        Object constant = ((LdcInsnNode) instructions.get(0)).cst;
        if (!action.expectedConstant().equals(constant)) {
            return Optional.of("expected constant \"" + action.expectedConstant() + "\" but found " + constant);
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
