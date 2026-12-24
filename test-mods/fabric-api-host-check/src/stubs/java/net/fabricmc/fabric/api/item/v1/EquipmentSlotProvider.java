package net.fabricmc.fabric.api.item.v1;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Compile-time stand-in for Fabric API's {@code EquipmentSlotProvider}; never packaged. */
@FunctionalInterface
public interface EquipmentSlotProvider {
    EquipmentSlot getEquipmentSlotForItem(LivingEntity entity, ItemStack stack);
}
