package dev.plexusmodloader.compat.forge.adapter;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The ID changes of one registry between NeoForge's clear and its next bake, as Forge's {@code IdMappingEvent} reports
 * them (ADR-0051 121). Keys are the entries' names; the class has no game type, so it is tested without the game.
 *
 * <p>NeoForge bakes a registry each time it freezes it. Before a bake that follows a partial clear ({@code
 * RegistryManager.applySnapshot}: a server's IDs, or the frozen ones again when a client leaves), the entries had other
 * IDs, which {@link #cleared} keeps. A bake without one is the game's own freeze, and its IDs are the frozen IDs.
 *
 * <p>Thread: not thread-safe; NeoForge clears and bakes a registry on one thread.
 *
 * @param <K> the type of an entry's name
 */
final class RegistryIdChanges<K> {

    /** One entry whose ID moved. */
    record Change(int oldId, int newId) {}

    /**
     * What a bake changed.
     *
     * @param changes the entries whose ID moved, in the order of the IDs before; empty after the game's own freeze
     * @param frozen whether the registry has its frozen IDs again
     */
    record Baked<K>(Map<K, Change> changes, boolean frozen) {}

    private Map<K, Integer> frozen;
    private Map<K, Integer> before;
    private boolean full;

    /**
     * Keeps {@code ids}, the IDs before a partial clear. A full clear keeps none: NeoForge then puts back a full copy of
     * the registry, and the next bake reports no change.
     */
    void cleared(boolean full, Map<K, Integer> ids) {
        this.full = full;
        before = full ? null : Map.copyOf(ids);
    }

    /** The changes up to this bake, given the IDs after it. */
    Baked<K> baked(Map<K, Integer> ids) {
        Map<K, Integer> previous = before;
        boolean restored = full;
        before = null;
        full = false;
        if (restored) {
            return new Baked<>(Map.of(), ids.equals(frozen));
        }
        if (previous == null) {
            // The game's own freeze, also when it freezes again with a late Forge mod's entries.
            frozen = Map.copyOf(ids);
            return new Baked<>(Map.of(), true);
        }
        Map<K, Change> changes = new LinkedHashMap<>();
        previous.entrySet().stream().sorted(Map.Entry.comparingByValue()).forEach(entry -> {
            Integer now = ids.get(entry.getKey());
            if (now != null && now.intValue() != entry.getValue().intValue()) {
                changes.put(entry.getKey(), new Change(entry.getValue(), now));
            }
        });
        return new Baked<>(Collections.unmodifiableMap(changes), ids.equals(frozen));
    }
}
