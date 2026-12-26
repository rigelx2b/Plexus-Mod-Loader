package net.fabricmc.fabric.api.event.registry;

import net.fabricmc.fabric.api.event.Event;

/** Compile-time stand-in for Fabric API's {@code DynamicRegistrySetupCallback}; never packaged. */
@FunctionalInterface
public interface DynamicRegistrySetupCallback {

    Event<DynamicRegistrySetupCallback> EVENT = null;

    void onRegistrySetup(DynamicRegistryView registryView);
}
