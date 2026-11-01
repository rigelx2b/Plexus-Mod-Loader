package net.fabricmc.fabric.api.registry.fluid;

import net.minecraft.tags.TagKey;
import net.minecraft.world.level.material.Fluid;

/** Compile-time stand-in for Fabric API's {@code EntityFluidInteractionRegistry}; never packaged. */
public final class EntityFluidInteractionRegistry {

    private EntityFluidInteractionRegistry() {}

    public static void register(TagKey<Fluid> fluid, FluidBehavior behavior) {
        throw new UnsupportedOperationException("stub");
    }
}
