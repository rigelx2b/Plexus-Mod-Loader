package net.fabricmc.fabric.api.client.render.fluid.v1;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;

/** Compile-time stand-in for Fabric API's {@code FluidRenderingRegistry}; never packaged. */
public final class FluidRenderingRegistry {

    private FluidRenderingRegistry() {}

    public static FluidRenderHandler get(Fluid fluid) {
        throw new UnsupportedOperationException("stub");
    }

    public static boolean isBlockTransparent(Block block) {
        throw new UnsupportedOperationException("stub");
    }
}
