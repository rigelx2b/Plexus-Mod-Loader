package net.fabricmc.fabric.api.registry;

import net.fabricmc.fabric.api.util.Item2ObjectMap;

/** Compile-time stand-in for Fabric API's {@code CompostableRegistry}; never packaged. */
public interface CompostableRegistry extends Item2ObjectMap<Float> {

    CompostableRegistry INSTANCE = null;
}
