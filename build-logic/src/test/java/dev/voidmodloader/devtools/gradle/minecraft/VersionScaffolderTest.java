package dev.voidmodloader.devtools.gradle.minecraft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class VersionScaffolderTest {

    @TempDir
    Path root;

    @Test
    void copiesModulesWithTheVersionRenamed() throws IOException {
        writeVersions("supported=26.2\ndefault=26.2\njava.26.2=25\n");
        write(
                "vml-version-adapter-v26_2/src/main/java/dev/voidmodloader/game/version/v26_2/Minecraft26_2Adapter.java",
                """
                package dev.voidmodloader.game.version.v26_2;
                /** Adapter for Minecraft 26.2, not 26.2.1 or 0.26.2; layer v26_2.GameLayer26_2 */
                final class Minecraft26_2Adapter {
                    static final String GAME_VERSION = "26.2";
                    static final String ID = "minecraft-26.2";
                    static final int UNRELATED = 126_2;
                }
                """);
        write(
                "vml-version-adapter-v26_2/src/main/resources/META-INF/services/dev.voidmodloader.game.version.GameVersionAdapter",
                "dev.voidmodloader.game.version.v26_2.Minecraft26_2Adapter\n");
        write("vml-game-v26_2/build.gradle.kts", "description = \"Game layer for Minecraft 26.2\"\n");
        write("vml-game-v26_2/src/main/java/dev/voidmodloader/game/layer/v26_2/GameLayer26_2.java", "class GameLayer26_2 {}\n");
        write("vml-game-v26_2/build/classes/Stale.class", "stale");
        write("vml-game-v26_2/logs/latest.log", "log");

        List<Path> created = VersionScaffolder.scaffold(root, "26.2", "26.3", 26);

        assertEquals(4, created.size());
        String adapter = Files.readString(root.resolve(
                "vml-version-adapter-v26_3/src/main/java/dev/voidmodloader/game/version/v26_3/Minecraft26_3Adapter.java"));
        assertTrue(adapter.contains("package dev.voidmodloader.game.version.v26_3;"), adapter);
        assertTrue(adapter.contains("Adapter for Minecraft 26.3, not 26.2.1 or 0.26.2; layer v26_3.GameLayer26_3"), adapter);
        assertTrue(adapter.contains("final class Minecraft26_3Adapter"), adapter);
        assertTrue(adapter.contains("GAME_VERSION = \"26.3\""), adapter);
        assertTrue(adapter.contains("\"minecraft-26.3\""), adapter);
        assertTrue(adapter.contains("UNRELATED = 126_2"), adapter);
        assertEquals(
                "dev.voidmodloader.game.version.v26_3.Minecraft26_3Adapter\n",
                Files.readString(root.resolve(
                        "vml-version-adapter-v26_3/src/main/resources/META-INF/services/dev.voidmodloader.game.version.GameVersionAdapter")));
        assertTrue(Files.exists(
                root.resolve("vml-game-v26_3/src/main/java/dev/voidmodloader/game/layer/v26_3/GameLayer26_3.java")));
        assertFalse(Files.exists(root.resolve("vml-game-v26_3/build")));
        assertFalse(Files.exists(root.resolve("vml-game-v26_3/logs")));

        MinecraftVersions versions = MinecraftVersions.read(root);
        assertEquals(List.of("26.2", "26.3"), versions.supported());
        assertEquals("26.2", versions.defaultVersion());
        assertEquals(26, versions.javaVersion("26.3"));
        assertTrue(Files.readString(root.resolve(MinecraftVersions.FILE)).startsWith("# comment\n"));
    }

    @Test
    void refusesUnknownSourcesAndExistingTargets() throws IOException {
        writeVersions("supported=26.2\ndefault=26.2\njava.26.2=25\n");
        Files.createDirectories(root.resolve("vml-version-adapter-v26_2"));
        Files.createDirectories(root.resolve("vml-game-v26_3"));

        assertThrows(IllegalArgumentException.class, () -> VersionScaffolder.scaffold(root, "26.1", "26.3", 25));
        assertThrows(IllegalArgumentException.class, () -> VersionScaffolder.scaffold(root, "26.2", "26.2", 25));
        assertThrows(IllegalArgumentException.class, () -> VersionScaffolder.scaffold(root, "26.2", "26.3", 25));
        assertThrows(IllegalArgumentException.class, () -> VersionScaffolder.scaffold(root, "26.2", "../x", 25));
    }

    @Test
    void parsesTheVersionsFile() {
        Properties properties = new Properties();
        properties.setProperty("supported", "26.2, 26.3-snapshot-1");
        properties.setProperty("default", "26.2");
        properties.setProperty("java.26.2", "25");
        properties.setProperty("java.26.3-snapshot-1", "26");

        MinecraftVersions versions = MinecraftVersions.parse(properties);

        assertEquals(List.of("26.2", "26.3-snapshot-1"), versions.supported());
        assertEquals("vml-game-v26_3_snapshot_1", MinecraftVersions.gameLayerModule("26.3-snapshot-1"));
        assertEquals("dev.voidmodloader.game.layer.v26_2.GameLayer26_2", MinecraftVersions.gameLayerClass("26.2"));
        assertEquals("26.3-snapshot-1", versions.versionOfModule("vml-game-v26_3_snapshot_1").orElseThrow());
        assertTrue(versions.versionOfModule("vml-game-api").isEmpty());

        properties.setProperty("default", "27.1");
        assertThrows(IllegalArgumentException.class, () -> MinecraftVersions.parse(properties));
        properties.setProperty("default", "26.2");
        properties.remove("java.26.2");
        assertThrows(IllegalArgumentException.class, () -> MinecraftVersions.parse(properties));
    }

    private void writeVersions(String content) throws IOException {
        write(MinecraftVersions.FILE, "# comment\n" + content);
    }

    private void write(String relative, String content) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}
