package dev.plexusmodloader.compat.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** A host that sorts reload listeners itself takes the game layer's listener; other hosts leave it to the game layer. */
class HostReloadListenersTest {

    @AfterEach
    void forget() {
        HostReloadListeners.clear();
    }

    @Test
    void withoutAHostTheGameLayerKeepsItsListener() {
        assertFalse(HostReloadListeners.handOver(HostReloadListeners.Kind.SERVER_DATA, new Object()));
        assertFalse(HostReloadListeners.handOver(HostReloadListeners.Kind.CLIENT_ASSETS, new Object()));
    }

    @Test
    void theHostGetsTheListenerOfTheKindItTook() {
        List<Object> server = new ArrayList<>();
        HostReloadListeners.takeOver(HostReloadListeners.Kind.SERVER_DATA, server::add);
        Object listener = new Object();

        assertTrue(HostReloadListeners.handOver(HostReloadListeners.Kind.SERVER_DATA, listener));
        assertFalse(HostReloadListeners.handOver(HostReloadListeners.Kind.CLIENT_ASSETS, new Object()));

        assertEquals(1, server.size());
        assertSame(listener, server.getFirst());
    }

    @Test
    void aKindIsTakenOnce() {
        HostReloadListeners.takeOver(HostReloadListeners.Kind.CLIENT_ASSETS, listener -> {});

        assertThrows(
                IllegalStateException.class,
                () -> HostReloadListeners.takeOver(HostReloadListeners.Kind.CLIENT_ASSETS, listener -> {}));
    }

    @Test
    void theHostsFailureReachesTheGameLayer() {
        HostReloadListeners.takeOver(HostReloadListeners.Kind.SERVER_DATA, listener -> {
            throw new IllegalStateException("no event");
        });

        assertThrows(
                IllegalStateException.class,
                () -> HostReloadListeners.handOver(HostReloadListeners.Kind.SERVER_DATA, new Object()));
    }
}
