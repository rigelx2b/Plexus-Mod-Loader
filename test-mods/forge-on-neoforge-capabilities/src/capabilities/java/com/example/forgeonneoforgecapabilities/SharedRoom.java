package com.example.forgeonneoforgecapabilities;

import java.util.Arrays;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;

/** A Forge item handler whose slots share one room: {@code room} items in all of them together. */
final class SharedRoom implements IItemHandler {

    private static final int SLOT = 64;

    private final int room;
    private final ItemStack[] slots;

    SharedRoom(int room, ItemStack... slots) {
        this.room = room;
        this.slots = slots;
    }

    int count() {
        return Arrays.stream(slots).mapToInt(ItemStack::getCount).sum();
    }

    @Override
    public int getSlots() {
        return slots.length;
    }

    @Override
    public ItemStack getStackInSlot(int slot) {
        return slots[slot];
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        ItemStack there = slots[slot];
        if (!there.isEmpty() && !ItemStack.isSameItemSameComponents(there, stack)) {
            return stack;
        }
        int taken = Math.min(stack.getCount(), Math.min(room - count(), SLOT - there.getCount()));
        if (!simulate && taken > 0) {
            slots[slot] = stack.copyWithCount(there.getCount() + taken);
        }
        return stack.copyWithCount(stack.getCount() - taken);
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        ItemStack there = slots[slot];
        int out = Math.min(amount, there.getCount());
        ItemStack taken = there.copyWithCount(out);
        if (!simulate) {
            slots[slot] = there.copyWithCount(there.getCount() - out);
        }
        return taken;
    }

    @Override
    public int getSlotLimit(int slot) {
        return SLOT;
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        return true;
    }

    /** One side's view of this store, an object of its own as many mods make them; every slot shows {@code slot}. */
    record Side(SharedRoom of, int slot, int getSlots) implements IItemHandler {

        @Override
        public ItemStack getStackInSlot(int any) {
            return of.getStackInSlot(slot);
        }

        @Override
        public ItemStack insertItem(int any, ItemStack stack, boolean simulate) {
            return of.insertItem(slot, stack, simulate);
        }

        @Override
        public ItemStack extractItem(int any, int amount, boolean simulate) {
            return of.extractItem(slot, amount, simulate);
        }

        @Override
        public int getSlotLimit(int any) {
            return of.getSlotLimit(slot);
        }

        @Override
        public boolean isItemValid(int any, ItemStack stack) {
            return of.isItemValid(slot, stack);
        }
    }
}
