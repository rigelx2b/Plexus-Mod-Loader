package net.fabricmc.fabric.api.object.builder.v1.block.entity;

import net.minecraft.world.level.block.Block;

/**
 * Compile-time stand-in for Fabric API's {@code FabricBlockEntityType}, which its class tweaker injects into
 * {@code BlockEntityType}; never packaged.
 */
public interface FabricBlockEntityType {

    void addValidBlock(Block block);
}
