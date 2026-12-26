package net.fabricmc.fabric.api.item.v1;

import net.minecraft.world.item.Item;

/** Compile-time stand-in for Fabric API's {@code FabricItem}; never packaged. */
public interface FabricItem {

    /** The game's {@code Item.Properties} implements it at run time. */
    interface Properties {
        default Item.Properties equipmentSlot(EquipmentSlotProvider equipmentSlotProvider) {
            throw new UnsupportedOperationException("stub");
        }
    }
}
