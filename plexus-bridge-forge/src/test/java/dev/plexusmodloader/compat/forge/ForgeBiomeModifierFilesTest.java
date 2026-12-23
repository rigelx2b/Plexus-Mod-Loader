package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** ADR-0051 169: a Forge mod's biome modifier files under the name NeoForge reads. */
class ForgeBiomeModifierFilesTest {

    @TempDir
    private Path folder;

    @Test
    void aModsOwnTypeIsCopiedUnchangedToNeoForgesFolder() throws IOException {
        String text = "{ \"type\": \"example:own\" }";
        Path jar = jar("own.jar", Map.of("data/example/forge/biome_modifier/sub/own.json", text));
        ForgeBiomeModifierFiles.Extracted extracted = ForgeBiomeModifierFiles.extract(jar, folder.resolve("cache"));
        assertEquals(List.of(), extracted.forgeTypes());
        assertEquals(
                text,
                Files.readString(
                        extracted.folder().orElseThrow().resolve("data/example/neoforge/biome_modifier/sub/own.json")));
        assertEquals(extracted, ForgeBiomeModifierFiles.extract(jar, folder.resolve("cache")));
    }

    @Test
    void forgesOwnTypesAreReportedAndNotCopied() throws IOException {
        String entry = "data/example/forge/biome_modifier/add.json";
        Path jar = jar("forge.jar", Map.of(entry, "{ \"type\": \"forge:add_features\" }"));
        ForgeBiomeModifierFiles.Extracted extracted = ForgeBiomeModifierFiles.extract(jar, folder.resolve("cache"));
        assertEquals(new ForgeBiomeModifierFiles.Extracted(Optional.empty(), List.of(entry)), extracted);
        assertFalse(Files.exists(folder.resolve("cache")));
    }

    @Test
    void changedContentGetsAnotherFolder() throws IOException {
        String entry = "data/example/forge/biome_modifier/own.json";
        Path one = jar("one.jar", Map.of(entry, "{ \"type\": \"example:a\" }"));
        Path two = jar("two.jar", Map.of(entry, "{ \"type\": \"example:b\" }"));
        assertNotEquals(
                ForgeBiomeModifierFiles.extract(one, folder.resolve("cache")).folder(),
                ForgeBiomeModifierFiles.extract(two, folder.resolve("cache")).folder());
    }

    @Test
    void otherFilesAreLeftAlone() {
        assertEquals(Optional.empty(), ForgeBiomeModifierFiles.neoForgeName("data/example/loot_modifiers/a.json"));
        assertEquals(
                Optional.empty(), ForgeBiomeModifierFiles.neoForgeName("data/a/worldgen/forge/biome_modifier/a.json"));
        assertEquals(Optional.empty(), ForgeBiomeModifierFiles.neoForgeName("data/example/forge/biome_modifier/"));
        assertEquals(Optional.empty(), ForgeBiomeModifierFiles.neoForgeName("data"));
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
