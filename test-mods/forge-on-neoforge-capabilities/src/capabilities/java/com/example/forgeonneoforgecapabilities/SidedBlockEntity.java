package com.example.forgeonneoforgecapabilities;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;

/** A Forge mod's block entity with an item handler of its own for each side. */
final class SidedBlockEntity extends BlockEntity {

    private final Map<Direction, LazyOptional<IItemHandler>> sides = new EnumMap<>(Direction.class);

    SidedBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, Function<Direction, IItemHandler> of) {
        super(type, pos, state);
        for (Direction side : Direction.values()) {
            IItemHandler handler = of.apply(side);
            sides.put(side, LazyOptional.of(() -> handler));
        }
    }

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
        return capability == ForgeCapabilities.ITEM_HANDLER && side != null
                ? sides.get(side).cast()
                : super.getCapability(capability, side);
    }
}
