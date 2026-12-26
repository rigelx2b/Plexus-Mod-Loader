package dev.plexusmodloader.compat.forge.adapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** ADR-0051 121: the ID changes {@link IdMappingAdapter} reports for one registry. */
class RegistryIdChangesTest {

    private static final Map<String, Integer> LOCAL = Map.of("stone", 1, "dirt", 2, "glass", 3);
    private static final Map<String, Integer> SERVER = Map.of("stone", 1, "dirt", 3, "glass", 2);

    @Test
    void theGamesOwnFreezeReportsNoChangeAndTheFrozenIds() {
        RegistryIdChanges<String> changes = new RegistryIdChanges<>();

        RegistryIdChanges.Baked<String> baked = changes.baked(LOCAL);

        assertEquals(Map.of(), baked.changes());
        assertTrue(baked.frozen());
    }

    @Test
    void aServersIdsReportTheMovedEntriesInTheOrderOfTheirIdsBefore() {
        RegistryIdChanges<String> changes = new RegistryIdChanges<>();
        changes.baked(LOCAL);

        changes.cleared(false, LOCAL);
        RegistryIdChanges.Baked<String> joined = changes.baked(SERVER);

        assertEquals(List.of("dirt", "glass"), List.copyOf(joined.changes().keySet()));
        assertEquals(new RegistryIdChanges.Change(2, 3), joined.changes().get("dirt"));
        assertEquals(new RegistryIdChanges.Change(3, 2), joined.changes().get("glass"));
        assertFalse(joined.frozen());

        changes.cleared(false, SERVER);
        RegistryIdChanges.Baked<String> left = changes.baked(LOCAL);

        assertEquals(new RegistryIdChanges.Change(3, 2), left.changes().get("dirt"));
        assertTrue(left.frozen(), "the client has its own IDs again");
    }

    @Test
    void anEntryTheServerLacksIsNoChange() {
        RegistryIdChanges<String> changes = new RegistryIdChanges<>();
        changes.baked(LOCAL);

        changes.cleared(false, LOCAL);
        RegistryIdChanges.Baked<String> baked = changes.baked(Map.of("stone", 1, "dirt", 2));

        assertEquals(Map.of(), baked.changes());
        assertFalse(baked.frozen());
    }

    @Test
    void aFullClearForgetsTheIdsBeforeButNotTheFrozenOnes() {
        RegistryIdChanges<String> changes = new RegistryIdChanges<>();
        changes.baked(LOCAL);

        changes.cleared(false, LOCAL);
        changes.cleared(true, Map.of());
        RegistryIdChanges.Baked<String> restored = changes.baked(SERVER);

        assertEquals(Map.of(), restored.changes());
        assertFalse(restored.frozen(), "a full copy is not the game's own freeze");

        changes.cleared(true, Map.of());
        assertTrue(changes.baked(LOCAL).frozen());
    }

    @Test
    void aSecondFreezeWithMoreEntriesMakesThoseTheFrozenIds() {
        RegistryIdChanges<String> changes = new RegistryIdChanges<>();
        changes.baked(LOCAL);
        Map<String, Integer> late = Map.of("stone", 1, "dirt", 2, "glass", 3, "late_block", 4);

        assertTrue(changes.baked(late).frozen());
        changes.cleared(false, late);

        RegistryIdChanges.Baked<String> reverted = changes.baked(late);
        assertEquals(Map.of(), reverted.changes());
        assertTrue(reverted.frozen());
    }
}
