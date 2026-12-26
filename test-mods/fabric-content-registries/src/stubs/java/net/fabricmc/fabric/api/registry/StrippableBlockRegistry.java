package net.fabricmc.fabric.api.registry;

import net.minecraft.world.level.block.Block;

/** Compile-time stand-in for Fabric API's {@code StrippableBlockRegistry}; never packaged. */
public final class StrippableBlockRegistry {

    private StrippableBlockRegistry() {}

    public static void register(Block input, Block stripped) {
        throw new UnsupportedOperationException("stub");
    }
}
