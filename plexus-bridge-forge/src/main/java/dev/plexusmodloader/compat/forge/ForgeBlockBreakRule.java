package dev.plexusmodloader.compat.forge;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.internal.transform.MethodTarget;
import dev.plexusmodloader.internal.transform.RedirectCall;
import dev.plexusmodloader.internal.transform.TransformFailurePolicy;
import dev.plexusmodloader.internal.transform.TransformRuleDefinition;
import java.util.List;
import java.util.Set;

/**
 * Forge on NeoForge (ADR-0051 81): the constructor of Forge's {@code BlockEvent.BreakEvent} asks the block for its
 * experience through {@code BlockState.getExpDrop(LevelReader, RandomSource, BlockPos, int, int)}, a member only
 * MinecraftForge's patched game has. The call goes to the adapter that posts the event instead ({@code
 * BlockBreakAdapter.experience}), which asks NeoForge's. Forge 26.1-62.0.9 to 26.3-66.1.12.
 *
 * <p>Thread: stateless.
 */
final class ForgeBlockBreakRule {

    static final MethodTarget CONSTRUCTOR = new MethodTarget(
            "net/minecraftforge/event/level/BlockEvent$BreakEvent",
            "<init>",
            "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;"
                    + "Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/entity/player/Player;"
                    + "Lnet/minecraftforge/common/util/Result;)V");

    static final MethodTarget EXPERIENCE = new MethodTarget(
            "net/minecraft/world/level/block/state/BlockState",
            "getExpDrop",
            "(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/util/RandomSource;"
                    + "Lnet/minecraft/core/BlockPos;II)I");

    private ForgeBlockBreakRule() {}

    static TransformRuleDefinition rule(String gameVersion) {
        return new TransformRuleDefinition(
                "plexus:forge_block_break_experience",
                "plexus",
                gameVersion,
                Set.of(GameSide.CLIENT, GameSide.DEDICATED_SERVER),
                CONSTRUCTOR,
                new RedirectCall(EXPERIENCE, 0, ForgeAdapterCheck.PACKAGE + "BlockBreakAdapter", "experience"),
                TransformFailurePolicy.DISABLE_RULE,
                List.of());
    }
}
