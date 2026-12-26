package com.example.compat.hostcheck;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.registry.RegistryAttribute;
import net.fabricmc.fabric.api.event.registry.RegistryAttributeHolder;
import net.fabricmc.fabric.api.item.v1.FabricItem;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Registers a hat whose equipment slot Fabric API's item module decides. Once the server has started, it names the slot a
 * zombie wears the hat in, and whether Fabric API's save data check covers items (only 26.3 has that check). Each result
 * is one log line.
 */
public final class HostCheckMod implements ModInitializer {

    private static final String PREFIX = "[fabric_api_host_check] ";

    private static Item hat;

    @Override
    public void onInitialize() {
        ResourceKey<Item> key =
                ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("fabric_api_host_check", "hat"));
        Item.Properties properties = new Item.Properties().setId(key);
        // Fabric API makes the game's class implement its interface.
        ((FabricItem.Properties) (Object) properties).equipmentSlot((entity, stack) -> EquipmentSlot.HEAD);
        hat = Registry.register(BuiltInRegistries.ITEM, key, new Item(properties));
        ServerLifecycleEvents.SERVER_STARTED.register(HostCheckMod::onServerStarted);
    }

    private static void onServerStarted(MinecraftServer server) {
        System.out.println(PREFIX + "save data check covers items: " + saveDataCheck());
        LivingEntity zombie = EntityTypes.ZOMBIE.create(server.overworld(), EntitySpawnReason.COMMAND);
        System.out.println(PREFIX + "hat slot: "
                + zombie.getEquipmentSlotForItem(new ItemStack(hat)).getName());
    }

    private static String saveDataCheck() {
        for (RegistryAttribute attribute : RegistryAttribute.values()) {
            if (attribute.name().equals("SAVE_DATA_VALIDATED")) {
                return String.valueOf(
                        RegistryAttributeHolder.get(Registries.ITEM).hasAttribute(attribute));
            }
        }
        return "not in this version";
    }
}
