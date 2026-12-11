package dev.plexusmodloader.compat.forge.fml;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * The saved keys in the game's {@code options.txt}, for the key mappings of Forge mods constructed after the options
 * were loaded ({@link ForgeLateMods}, ADR-0051 54). Minecraft's {@code Options.load} reads a line as the option name
 * before the first {@code ':'} and its value after it; NeoForge's {@code Options.processOptions} reads a key mapping's
 * value {@code key_<name>} as {@code <key>} or {@code <key>:<modifier>} (checked with {@code javap} on NeoForge
 * 26.2.0.93's patched client).
 *
 * <p>Thread: any; stateless.
 */
final class SavedKeys {

    private SavedKeys() {}

    /**
     * The {@code key_} options of the options file {@code file}, by option name; none when it does not exist or cannot
     * be read, which is reported to {@code log}.
     */
    static Map<String, String> read(Path file, Consumer<String> log) {
        if (!Files.isRegularFile(file)) {
            return Map.of();
        }
        try {
            return of(Files.readAllLines(file, StandardCharsets.UTF_8));
        } catch (IOException e) {
            log.accept("Forge on NeoForge: " + file + " could not be read for the saved keys of Forge mods constructed"
                    + " late (" + e + "); they keep their default keys");
            return Map.of();
        }
    }

    /** {@link #read} for the file's {@code lines}. */
    static Map<String, String> of(List<String> lines) {
        Map<String, String> keys = new LinkedHashMap<>();
        for (String line : lines) {
            int colon = line.indexOf(':');
            if (colon > 0 && line.startsWith("key_")) {
                keys.put(line.substring(0, colon), line.substring(colon + 1));
            }
        }
        return keys;
    }

    /** The key name of a saved key mapping {@code value}. */
    static String key(String value) {
        int colon = value.indexOf(':');
        return colon < 0 ? value : value.substring(0, colon);
    }

    /** The modifier name of a saved key mapping {@code value}, when it has one. */
    static Optional<String> modifier(String value) {
        String[] parts = value.split(":");
        return parts.length < 2 ? Optional.empty() : Optional.of(parts[1]);
    }
}
