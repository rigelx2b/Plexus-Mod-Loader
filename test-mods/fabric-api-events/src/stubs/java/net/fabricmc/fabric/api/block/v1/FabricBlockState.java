package net.fabricmc.fabric.api.block.v1;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndLightGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/** Stand-in for Fabric API's interface, which Fabric API injects into {@code BlockState}; never packaged. */
public interface FabricBlockState {
    BlockState getAppearance(
            BlockAndLightGetter level, BlockPos pos, Direction side, BlockState sourceState, BlockPos sourcePos);

    float getProvidedEnchantmentPower(BlockGetter level, BlockPos pos);
}
