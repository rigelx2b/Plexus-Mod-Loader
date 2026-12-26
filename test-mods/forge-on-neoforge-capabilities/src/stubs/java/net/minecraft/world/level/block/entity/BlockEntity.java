package net.minecraft.world.level.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;

/** Compile-time stand-in for BlockEntity in MinecraftForge's patched game, which is a capability provider. */
public abstract class BlockEntity {

    public BlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        throw new UnsupportedOperationException("stand-in");
    }

    public <T> LazyOptional<T> getCapability(Capability<T> capability) {
        throw new UnsupportedOperationException("stand-in");
    }

    public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
        throw new UnsupportedOperationException("stand-in");
    }

    public void invalidateCaps() {
        throw new UnsupportedOperationException("stand-in");
    }
}
