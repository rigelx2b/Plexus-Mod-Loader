package dev.plexusmodloader.compat.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** ADR-0051 54: the host's deferred construction runs once, at the game layer's hook. */
class HostLateConstructionTest {

    @AfterEach
    void forget() {
        HostLateConstruction.clear();
    }

    @Test
    void deferredWorkRunsOnce() {
        AtomicInteger runs = new AtomicInteger();
        HostLateConstruction.defer(runs::incrementAndGet);

        assertTrue(HostLateConstruction.pending());
        HostLateConstruction.run();
        HostLateConstruction.run();

        assertEquals(1, runs.get());
        assertFalse(HostLateConstruction.pending());
    }

    @Test
    void theHookDoesNothingWithoutDeferredWork() {
        HostLateConstruction.run();

        assertFalse(HostLateConstruction.pending());
    }

    @Test
    void workIsDeferredOnlyOnce() {
        HostLateConstruction.defer(() -> {});

        assertThrows(IllegalStateException.class, () -> HostLateConstruction.defer(() -> {}));
    }

    @Test
    void aFailureReachesTheCaller() {
        HostLateConstruction.defer(() -> {
            throw new IllegalStateException("construction failed");
        });

        assertEquals(
                "construction failed",
                assertThrows(IllegalStateException.class, HostLateConstruction::run)
                        .getMessage());
        assertFalse(HostLateConstruction.pending());
    }
}
