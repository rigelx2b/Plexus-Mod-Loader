package net.fabricmc.fabric.api.event.registry;

import java.util.Optional;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;

/** Compile-time stand-in for Fabric API's {@code DynamicRegistryView}; never packaged. */
public interface DynamicRegistryView {

    <T> Optional<Registry<T>> getOptional(ResourceKey<? extends Registry<? extends T>> registryRef);
}
