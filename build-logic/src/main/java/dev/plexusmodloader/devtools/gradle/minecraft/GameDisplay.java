package dev.plexusmodloader.devtools.gradle.minecraft;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Whether the machine has a display that a client run can open its video backend on. A client that stops before its window
 * still initialises GLFW or SDL, which fails without one.
 */
public final class GameDisplay {

    private GameDisplay() {}

    /** Why this machine has no display, or empty when it has one ({@link #missing(String, Map)}). */
    public static Optional<String> missing() {
        return missing(System.getProperty("os.name"), System.getenv());
    }

    /**
     * Why there is no display, or empty when there is one. Windows and macOS always count as having one; any other system
     * needs {@code DISPLAY} (X11) or {@code WAYLAND_DISPLAY}.
     */
    static Optional<String> missing(String osName, Map<String, String> environment) {
        String os = osName.toLowerCase(Locale.ROOT);
        if (os.startsWith("windows") || os.startsWith("mac")) {
            return Optional.empty();
        }
        boolean named = !environment.getOrDefault("DISPLAY", "").isBlank()
                || !environment.getOrDefault("WAYLAND_DISPLAY", "").isBlank();
        return named ? Optional.empty() : Optional.of("no display: neither DISPLAY nor WAYLAND_DISPLAY is set");
    }
}
