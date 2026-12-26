package net.fabricmc.fabric.api.event.registry;

import com.mojang.serialization.Codec;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;

/** Compile-time stand-in for Fabric API's {@code DynamicRegistries}; never packaged. */
public final class DynamicRegistries {

    private DynamicRegistries() {}

    public static <T> void register(ResourceKey<? extends Registry<T>> key, Codec<T> codec) {}
}
