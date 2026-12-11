package dev.plexusmodloader.bootstrap;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.plexusmodloader.runtime.PlexusRuntime;
import org.junit.jupiter.api.Test;

class PlexusLauncherMainTest {

    @Test
    void addsNothingWithoutAnError() {
        assertEquals("", PlexusLauncherMain.modsOnStack(new PlexusRuntime(), null));
    }

    @Test
    void addsNothingBeforeTheAttributionIndexIsBuilt() {
        assertEquals("", PlexusLauncherMain.modsOnStack(new PlexusRuntime(), new IllegalStateException("early")));
    }
}
