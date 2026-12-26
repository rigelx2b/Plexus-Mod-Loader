package com.example.forgeonneoforgecapabilities;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;

/** A block entity as Forge mods write one: its own item handler, everything else from {@code super}. */
public final class StoreBlockEntity extends BlockEntity {

    private final OneSlot slot;
    private final LazyOptional<IItemHandler> items;
    private boolean invalidated;

    public StoreBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, ItemStack stack) {
        super(type, pos, state);
        slot = new OneSlot(stack);
        items = LazyOptional.of(() -> slot);
    }

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
        return capability == ForgeCapabilities.ITEM_HANDLER ? items.cast() : super.getCapability(capability, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        items.invalidate();
        invalidated = true;
    }

    int left() {
        return slot.getStackInSlot(0).getCount();
    }

    boolean invalidated() {
        return invalidated;
    }
}
