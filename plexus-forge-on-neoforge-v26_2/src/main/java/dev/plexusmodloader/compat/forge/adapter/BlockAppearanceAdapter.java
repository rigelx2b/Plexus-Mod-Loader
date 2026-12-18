package dev.plexusmodloader.compat.forge.adapter;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A block's appearance on one side (ADR-0051 113): MinecraftForge's patch gives {@code BlockState} a {@code
 * getAppearance} that takes the level as a {@code BlockAndTintGetter}; NeoForge's takes it as a {@code
 * BlockAndLightGetter}, which {@code BlockAndTintGetter} extends. Both ask the block ({@code javap}, Forge {@code
 * 26.2-65.1.9}, NeoForge {@code 26.2.0.95}). A Forge mod's call comes here ({@code ForgeMemberCalls}) and is passed on to
 * NeoForge's method.
 *
 * <p>Thread: as the caller; stateless.
 */
public final class BlockAppearanceAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        // Nothing to listen to: the calls come to getAppearance.
    }

    /** In place of Forge's {@code state.getAppearance(level, pos, side, queryState, queryPos)}: NeoForge's. */
    public static BlockState getAppearance(
            BlockState state,
            BlockAndTintGetter level,
            BlockPos pos,
            Direction side,
            BlockState queryState,
            BlockPos queryPos) {
        return state.getAppearance(level, pos, side, queryState, queryPos);
    }
}
