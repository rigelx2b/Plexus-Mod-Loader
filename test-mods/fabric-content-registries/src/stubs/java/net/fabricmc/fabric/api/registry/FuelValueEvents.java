package net.fabricmc.fabric.api.registry;

import net.fabricmc.fabric.api.event.Event;
import net.minecraft.world.level.block.entity.FuelValues;

/** Compile-time stand-in for Fabric API's {@code FuelValueEvents}; never packaged. */
public interface FuelValueEvents {

    Event<BuildCallback> BUILD = null;

    interface Context {}

    @FunctionalInterface
    interface BuildCallback {
        void build(FuelValues.Builder builder, Context context);
    }
}
