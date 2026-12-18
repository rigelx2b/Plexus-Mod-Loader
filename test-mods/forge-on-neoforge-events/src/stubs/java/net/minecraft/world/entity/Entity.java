package net.minecraft.world.entity;

import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;

/** Compile-time stand-in for Entity in MinecraftForge's patched game, which is a capability provider. */
public class Entity {

    public <T> LazyOptional<T> getCapability(Capability<T> capability) {
        throw new UnsupportedOperationException("stand-in");
    }
}
