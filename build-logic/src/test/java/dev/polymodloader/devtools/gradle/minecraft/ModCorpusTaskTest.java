package dev.polymodloader.devtools.gradle.minecraft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModCorpusTaskTest {

    @TempDir
    Path output;

    @Test
    void jarsTheLockNoLongerListsAreRemoved() throws IOException {
        Path listed = touch("forge/libIPN-forge-26.2-6.9.0.jar");
        Path replaced = touch("forge/libIPN-forge-26.3-6.9.0.jar");
        Path otherLoader = touch("fabric/sodium.jar");

        int removed = ModCorpusTask.removeUnlisted(output, Set.of(listed, otherLoader));

        assertEquals(1, removed);
        assertTrue(Files.exists(listed));
        assertTrue(Files.exists(otherLoader));
        assertFalse(Files.exists(replaced));
    }

    @Test
    void onlyJarsInLoaderFoldersAreTouched() throws IOException {
        Path note = touch("forge/README.txt");
        Path elsewhere = touch("nested/some.jar");

        assertEquals(0, ModCorpusTask.removeUnlisted(output, Set.of()));

        assertTrue(Files.exists(note));
        assertTrue(Files.exists(elsewhere));
    }

    @Test
    void missingLoaderFoldersAreFine() throws IOException {
        assertEquals(0, ModCorpusTask.removeUnlisted(output, Set.of()));
    }

    private Path touch(String path) throws IOException {
        Path file = output.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, path);
        return file;
    }
}
