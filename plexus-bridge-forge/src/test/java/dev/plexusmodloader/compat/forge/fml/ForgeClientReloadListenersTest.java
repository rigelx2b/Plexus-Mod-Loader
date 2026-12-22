package dev.plexusmodloader.compat.forge.fml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The list of reload listeners Forge mods add to after NeoForge has sorted it (ADR-0051 165). */
class ForgeClientReloadListenersTest {

    @Test
    void anUnmodifiableListCanBeAddedToAfterwardsAndKeepsItsOrder() throws ReflectiveOperationException {
        Manager manager = new Manager(Collections.unmodifiableList(List.of("vanilla", "neoforge")));
        assertThrows(UnsupportedOperationException.class, () -> manager.register("forge"));

        ForgeClientReloadListeners.replaceListeners(manager);
        manager.register("forge");

        assertEquals(List.of("vanilla", "neoforge", "forge"), manager.listeners);
    }

    @Test
    void aManagerWithoutTheListIsReported() {
        assertThrows(NoSuchFieldException.class, () -> ForgeClientReloadListeners.replaceListeners(new Object()));
    }

    /** The shape of NeoForge's {@code ReloadableResourceManager}. */
    private static final class Manager {
        private List<String> listeners;

        private Manager(List<String> listeners) {
            this.listeners = listeners;
        }

        private void register(String listener) {
            listeners.add(listener);
        }
    }
}
