package dev.plexusmodloader.runtime;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.runtime.diagnostics.PlexusLaunchException;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** ADR-0026 45: a host that refuses Plexus Mods' payloads stops the launch only when a mod sends some. */
class RefusedPayloadsTest {

    @Test
    void theMessageNamesTheModsTheHostAndTheVersion() {
        PlexusLaunchException stopped = assertThrows(
                PlexusLaunchException.class,
                () -> PlexusRuntime.refusePayloads(
                        "NeoForge 21.1.265", "1.21.1", new TreeSet<>(Set.of("greeter", "atlas"))));

        assertTrue(stopped.getMessage().contains("PLEXUS-COMPAT-234"), stopped.getMessage());
        assertTrue(
                stopped.getMessage().contains("NeoForge 21.1.265 on Minecraft 1.21.1: atlas, greeter."),
                stopped.getMessage());
    }

    @Test
    void withoutSuchModsTheGameStarts() {
        assertDoesNotThrow(() -> PlexusRuntime.refusePayloads("NeoForge 21.1.265", "1.21.1", Set.of()));
    }
}
