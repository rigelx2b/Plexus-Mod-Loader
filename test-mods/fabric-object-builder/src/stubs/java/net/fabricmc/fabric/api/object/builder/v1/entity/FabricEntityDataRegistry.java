package net.fabricmc.fabric.api.object.builder.v1.entity;

import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.resources.Identifier;

/** Compile-time stand-in for Fabric API's {@code FabricEntityDataRegistry}; never packaged. */
public final class FabricEntityDataRegistry {

    private FabricEntityDataRegistry() {}

    public static void register(Identifier id, EntityDataSerializer<?> handler) {}

    public static EntityDataSerializer<?> get(Identifier id) {
        throw new UnsupportedOperationException("stub");
    }
}
