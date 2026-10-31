package com.example.compat.objectbuilder;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityType;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityDataRegistry;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityTypes;

/**
 * Uses Fabric API's object builder module as a Fabric mod does, during mod initialisation, and reads what each call
 * changed in the game once the server has started. Each result is one log line.
 */
public final class ObjectBuilderMod implements ModInitializer {

    private static final String PREFIX = "[fabric_object_builder] ";
    private static final Identifier SERIALIZER_ID = Identifier.fromNamespaceAndPath("fabric_object_builder", "counter");
    private static final EntityDataSerializer<Integer> SERIALIZER =
            EntityDataSerializer.forValueType(ByteBufCodecs.VAR_INT);

    @Override
    public void onInitialize() {
        FabricDefaultAttributeRegistry.MODIFY.register(context ->
                context.modify(EntityTypes.ZOMBIE, (type, builder) -> builder.add(Attributes.MAX_HEALTH, 42.0)));
        ((FabricBlockEntityType) BlockEntityTypes.FURNACE).addValidBlock(Blocks.SMOKER);
        FabricEntityDataRegistry.register(SERIALIZER_ID, SERIALIZER);
        // As a mod adding a mob does for FabricDefaultAttributeRegistry.register: built during initialisation.
        AttributeSupplier mobAttributes = Mob.createMobAttributes().build();
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            System.out.println(PREFIX + "default max health of minecraft:zombie: "
                    + DefaultAttributes.getSupplier(EntityTypes.ZOMBIE).getBaseValue(Attributes.MAX_HEALTH));
            System.out.println(PREFIX + "minecraft:furnace block entity type accepts minecraft:smoker: "
                    + BlockEntityTypes.FURNACE.isValid(Blocks.SMOKER.defaultBlockState()));
            System.out.println(PREFIX + "entity data serializer fabric_object_builder:counter registered: "
                    + (FabricEntityDataRegistry.get(SERIALIZER_ID) == SERIALIZER));
            System.out.println(PREFIX + "mob attributes built in onInitialize, max health: "
                    + mobAttributes.getBaseValue(Attributes.MAX_HEALTH));
        });
    }
}
