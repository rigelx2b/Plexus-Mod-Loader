package dev.plexusmodloader.compat.forge.fml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** ADR-0051 54: the saved keys of key mappings that Forge mods constructed late add. */
class SavedKeysTest {

    @Test
    void keyLinesAreReadByNameWithTheirValueAfterTheFirstColon() {
        Map<String, String> keys = SavedKeys.of(List.of(
                "version:4671",
                "key_key.jump:key.keyboard.space",
                "key_key.late.probe:key.keyboard.k:SHIFT",
                "lastServer:example.org:25565",
                ":key_odd",
                "key_broken"));

        assertEquals(Map.of("key_key.jump", "key.keyboard.space", "key_key.late.probe", "key.keyboard.k:SHIFT"), keys);
    }

    @Test
    void aValueIsAKeyAndAnOptionalModifierAsNeoForgeReadsIt() {
        assertEquals("key.keyboard.k", SavedKeys.key("key.keyboard.k:SHIFT"));
        assertEquals(Optional.of("SHIFT"), SavedKeys.modifier("key.keyboard.k:SHIFT"));
        assertEquals("key.mouse.left", SavedKeys.key("key.mouse.left"));
        assertEquals(Optional.empty(), SavedKeys.modifier("key.mouse.left"));
    }

    @Test
    void aMissingFileHasNoSavedKeys(@TempDir Path folder) {
        List<String> log = new ArrayList<>();

        assertEquals(Map.of(), SavedKeys.read(folder.resolve("options.txt"), log::add));
        assertTrue(log.isEmpty());
    }

    @Test
    void theOptionsFileIsReadAsUtf8(@TempDir Path folder) throws IOException {
        Path options = folder.resolve("options.txt");
        Files.writeString(options, "key_key.lét:key.keyboard.l\nlang:en_us\n", StandardCharsets.UTF_8);

        assertEquals(Map.of("key_key.lét", "key.keyboard.l"), SavedKeys.read(options, line -> {}));
    }
}
