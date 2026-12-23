package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** ADR-0051 169: Forge applies the loot modifiers its lists name, NeoForge every file in the folder. */
class ForgeLootModifierFilesTest {

    private static final String LISTED = "data/example/loot_modifiers/listed.json";
    private static final String UNLISTED = "data/example/loot_modifiers/sub/unlisted.json";

    @TempDir
    private Path folder;

    @Test
    void theListAndTheFilesNoListNamesAreLeftOut() throws IOException {
        Path jar = jar(
                "one.jar",
                Map.of(
                        ForgeLootModifierFiles.LIST,
                        "{\"replace\": false, \"entries\": [\"example:listed\"]}",
                        LISTED,
                        "{}",
                        UNLISTED,
                        "{}",
                        "data/example/loot_tables/a.json",
                        "{}"));
        assertEquals(
                Map.of(jar, Set.of(ForgeLootModifierFiles.LIST, UNLISTED)),
                ForgeLootModifierFiles.unread(List.of(jar)));
    }

    @Test
    void anotherForgeModsListCounts() throws IOException {
        Path files = jar("files.jar", Map.of(LISTED, "{}"));
        Path list = jar("list.jar", Map.of(ForgeLootModifierFiles.LIST, "{\"entries\": [\"example:listed\"]}"));
        assertEquals(
                Map.of(list, Set.of(ForgeLootModifierFiles.LIST)), ForgeLootModifierFiles.unread(List.of(files, list)));
    }

    @Test
    void aBrokenListNamesNothing() throws IOException {
        Path jar = jar("broken.jar", Map.of(ForgeLootModifierFiles.LIST, "{", LISTED, "{}"));
        assertEquals(
                Map.of(jar, Set.of(ForgeLootModifierFiles.LIST, LISTED)), ForgeLootModifierFiles.unread(List.of(jar)));
    }

    private Path jar(String name, Map<String, String> entries) throws IOException {
        Path jar = folder.resolve(name);
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(jar))) {
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                output.putNextEntry(new JarEntry(entry.getKey()));
                output.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                output.closeEntry();
            }
        }
        return jar;
    }
}
