package dev.plexusmodloader.compat.bridge;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.lang.classfile.Opcode;
import java.util.Optional;

/**
 * Forge on NeoForge: what one method call in a Forge mod's class becomes as the class loads. The NeoForge host renames
 * on FML's own ASM ({@code ForgeFluidTypeNames} in the host) and the pre-launch link check on the bridge's
 * ({@code ForgeFluidRenames} in the Forge bridge), so the two cannot share a visitor; both ask this record, which has no
 * ASM type, and write the call it gives. A rule added here reaches both, so the classes the game loads and the classes
 * the link check reads stay the same (ADR-0051 135, where the host lacked a rule the check had).
 *
 * <p>Opcodes are the class file's ({@link Opcode#bytecode()}), the same numbers as ASM's {@code Opcodes}.
 *
 * <p>Thread: immutable.
 *
 * @param dropLastArgument whether a {@code pop} of the last argument comes before the call
 * @param opcode the call's opcode
 * @param owner the call's owner (internal name), before the class renames
 * @param name the method's name
 * @param descriptor the method's descriptor, before the class renames
 * @param isInterface whether the owner is an interface
 */
@ApiStability(StabilityLevel.INTERNAL)
public record ForgeCallRewrite(
        boolean dropLastArgument, int opcode, String owner, String name, String descriptor, boolean isInterface) {

    private static final int INVOKESPECIAL = Opcode.INVOKESPECIAL.bytecode();
    private static final int INVOKESTATIC = Opcode.INVOKESTATIC.bytecode();

    /** The call that replaces {@code opcode owner.name descriptor}; the same call when nothing changes it. */
    public static ForgeCallRewrite of(int opcode, String owner, String name, String descriptor, boolean isInterface) {
        // ADR-0051 135: BlockStateModel.super.collectParts(..., data) and Forge's other two model methods run the
        // adapter interface's default, which the class now implements in place of BlockStateModel; the adapter's
        // static answer would call the class's own override again, without end.
        if (opcode == INVOKESPECIAL
                && owner.equals(ForgeClassRenames.BLOCK_STATE_MODEL)
                && ForgeMemberCalls.answer(owner, name, descriptor).isPresent()) {
            return new ForgeCallRewrite(
                    false, INVOKESPECIAL, ForgeClassRenames.FORGE_BLOCK_STATE_MODEL, name, descriptor, true);
        }
        // ADR-0051 84: a method only Forge's patch adds, answered by an adapter.
        // ADR-0051 88: a static Forge method whose body does not link next to NeoForge.
        Optional<ForgeMemberCalls.Answer> answer = opcode == INVOKESTATIC
                ? ForgeMemberCalls.staticCall(owner, name, descriptor)
                : ForgeMemberCalls.answer(owner, name, descriptor);
        if (answer.isPresent()) {
            return new ForgeCallRewrite(
                    false,
                    INVOKESTATIC,
                    answer.get().owner(),
                    answer.get().name(),
                    answer.get().descriptor(),
                    false);
        }
        // ADR-0051 89: a call whose last argument NeoForge's member does not take.
        Optional<String> vanilla = ForgeClassRenames.withoutLastArgument(owner, name, descriptor);
        // ADR-0051 101: a method of a renamed class that NeoForge's names otherwise.
        String renamed = ForgeFluidTypes.METHODS.getOrDefault(owner + "." + name + descriptor, name);
        return new ForgeCallRewrite(
                vanilla.isPresent(), opcode, owner, renamed, vanilla.orElse(descriptor), isInterface);
    }
}
