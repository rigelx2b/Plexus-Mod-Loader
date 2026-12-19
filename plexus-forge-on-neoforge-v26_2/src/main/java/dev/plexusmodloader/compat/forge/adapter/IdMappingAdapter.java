package dev.plexusmodloader.compat.forge.adapter;

import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraftforge.registries.IdMappingEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.registries.ModifyRegistriesEvent;
import net.neoforged.neoforge.registries.callback.BakeCallback;
import net.neoforged.neoforge.registries.callback.ClearCallback;

/**
 * Forge's {@code IdMappingEvent} (ADR-0051 121): a registry's IDs may have changed, and mods that keep IDs read them
 * again.
 *
 * <p>Forge posts the event when it freezes its registries, when a client takes a server's IDs and when it goes back to
 * its own. NeoForge has no such event. It clears and bakes each registry instead: its freeze bakes every registry, and
 * {@code RegistryManager.applySnapshot}, used for a server's IDs and for the frozen ones when a client leaves, clears
 * and bakes each one it changes. This adapter adds a clear and a bake callback to every registry and posts the Forge event
 * after each bake, on Forge's static bus, when it has listeners. The event names that one registry, with the entries
 * whose ID moved since the clear ({@link RegistryIdChanges}).
 *
 * <p>Unlike Forge, which posts one event for all registries, a listener gets one event per registry.
 */
public final class IdMappingAdapter implements ForgeAdapter {

    private final Set<Registry<?>> watched = Collections.newSetFromMap(new IdentityHashMap<>());

    /** A registry's callbacks. */
    private static final class Watcher<T> implements ClearCallback<T>, BakeCallback<T> {

        private final RegistryIdChanges<Identifier> changes = new RegistryIdChanges<>();

        @Override
        public void onClear(Registry<T> registry, boolean full) {
            changes.cleared(full, full ? Map.of() : ids(registry));
        }

        @Override
        public void onBake(Registry<T> registry) {
            RegistryIdChanges.Baked<Identifier> baked = changes.baked(ids(registry));
            if (!IdMappingEvent.BUS.hasListeners()) {
                return;
            }
            Map<Identifier, IdMappingEvent.IdRemapping> remaps = new LinkedHashMap<>();
            baked.changes()
                    .forEach((name, change) ->
                            remaps.put(name, new IdMappingEvent.IdRemapping(change.oldId(), change.newId())));
            IdMappingEvent.BUS.post(new IdMappingEvent(Map.of(registry.key().identifier(), remaps), baked.frozen()));
        }

        private static Map<Identifier, Integer> ids(Registry<?> registry) {
            Map<Identifier, Integer> ids = new HashMap<>();
            for (Identifier name : registry.keySet()) {
                ids.put(name, registry.getId(name));
            }
            return ids;
        }
    }

    @Override
    public void install(AdapterHost host) {
        // Every registry there is now; a Forge mod constructed late (ADR-0051 54) comes after NeoForge's event.
        BuiltInRegistries.REGISTRY.forEach(this::watch);
        host.mod()
                .addListener(
                        EventPriority.LOWEST,
                        false,
                        ModifyRegistriesEvent.class,
                        event -> event.getRegistries().forEach(this::watch));
    }

    private synchronized <T> void watch(Registry<T> registry) {
        if (watched.add(registry)) {
            registry.addCallback(new Watcher<T>());
        }
    }
}
