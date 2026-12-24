package dev.plexusmodloader.devtools.gradle.minecraft;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class GameDisplayTest {

    private static final Optional<String> NONE =
            Optional.of("no display: neither DISPLAY nor WAYLAND_DISPLAY is set");

    @Test
    void linuxNeedsADisplayVariable() {
        assertEquals(NONE, GameDisplay.missing("Linux", Map.of()));
        assertEquals(NONE, GameDisplay.missing("Linux", Map.of("DISPLAY", "", "WAYLAND_DISPLAY", "")));
        assertEquals(Optional.empty(), GameDisplay.missing("Linux", Map.of("DISPLAY", ":0")));
        assertEquals(Optional.empty(), GameDisplay.missing("Linux", Map.of("WAYLAND_DISPLAY", "wayland-0")));
    }

    @Test
    void windowsAndMacOsHaveOneWithoutTheVariables() {
        assertEquals(Optional.empty(), GameDisplay.missing("Windows 11", Map.of()));
        assertEquals(Optional.empty(), GameDisplay.missing("Mac OS X", Map.of()));
    }
}
