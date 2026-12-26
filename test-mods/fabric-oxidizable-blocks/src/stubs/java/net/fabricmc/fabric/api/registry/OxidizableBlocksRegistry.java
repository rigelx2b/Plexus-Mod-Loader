package net.fabricmc.fabric.api.registry;

import net.minecraft.world.level.block.Block;

/** Compile-time stand-in for Fabric API's {@code OxidizableBlocksRegistry}; never packaged. */
public final class OxidizableBlocksRegistry {

    private OxidizableBlocksRegistry() {}

    public static void registerNextStage(Block from, Block to) {
        throw new UnsupportedOperationException("stub");
    }

    public static void registerWaxable(Block unwaxed, Block waxed) {
        throw new UnsupportedOperationException("stub");
    }
}
