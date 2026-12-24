package net.fabricmc.fabric.api.event.registry;

import net.minecraft.resources.ResourceKey;

/** Compile-time stand-in for Fabric API's {@code RegistryAttributeHolder}; never packaged. */
public interface RegistryAttributeHolder {

    static RegistryAttributeHolder get(ResourceKey<?> key) {
        throw new UnsupportedOperationException("stub");
    }

    boolean hasAttribute(RegistryAttribute attribute);
}
