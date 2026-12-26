package net.fabricmc.fabric.api.util;

import net.minecraft.world.level.ItemLike;

/** Compile-time stand-in for Fabric API's {@code Item2ObjectMap}; never packaged. */
public interface Item2ObjectMap<V> {

    void add(ItemLike item, V value);
}
