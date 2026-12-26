package com.example.compat.dynamicregistry;

import com.mojang.serialization.Codec;
import java.util.concurrent.atomic.AtomicBoolean;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.registry.DynamicRegistries;
import net.fabricmc.fabric.api.event.registry.DynamicRegistrySetupCallback;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

/**
 * Registers a dynamic registry through Fabric API's registry sync module, as a Fabric mod does, and reads the entry its
 * data pack gives it once the server has started. Each result is one log line.
 */
public final class DynamicRegistryMod implements ModInitializer {

    private static final String PREFIX = "[fabric_dynamic_registry] ";
    private static final ResourceKey<Registry<String>> DEMO =
            ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath("fabric_dynamic_registry", "demo"));
    private static final AtomicBoolean SETUP_SEEN = new AtomicBoolean();

    @Override
    public void onInitialize() {
        DynamicRegistries.register(DEMO, Codec.STRING);
        DynamicRegistrySetupCallback.EVENT.register(view -> {
            if (!SETUP_SEEN.getAndSet(true)) {
                System.out.println(PREFIX + "DynamicRegistrySetupCallback sees fabric_dynamic_registry:demo: "
                        + view.getOptional(DEMO).isPresent());
            }
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server ->
                System.out.println(PREFIX + "fabric_dynamic_registry:demo has fabric_dynamic_registry:sample = "
                        + server.registryAccess()
                                .lookup(DEMO)
                                .flatMap(registry -> registry.getOptional(
                                        Identifier.fromNamespaceAndPath("fabric_dynamic_registry", "sample")))
                                .orElse("<missing>")));
    }
}
