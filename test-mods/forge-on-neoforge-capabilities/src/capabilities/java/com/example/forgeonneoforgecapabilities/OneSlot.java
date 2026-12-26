package com.example.forgeonneoforgecapabilities;

import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;

/** A Forge item handler with one slot. */
final class OneSlot implements IItemHandler {

    private ItemStack stack;

    OneSlot(ItemStack stack) {
        this.stack = stack;
    }

    @Override
    public int getSlots() {
        return 1;
    }

    @Override
    public ItemStack getStackInSlot(int slot) {
        return stack;
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack added, boolean simulate) {
        return added;
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        int out = Math.min(amount, stack.getCount());
        ItemStack taken = stack.copyWithCount(out);
        if (!simulate) {
            stack = stack.copyWithCount(stack.getCount() - out);
        }
        return taken;
    }

    @Override
    public int getSlotLimit(int slot) {
        return 64;
    }

    @Override
    public boolean isItemValid(int slot, ItemStack added) {
        return false;
    }
}
