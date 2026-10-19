package dev.voidmodloader.game.layer.v26_2;

import dev.voidmodloader.game.version.layer.NativeDeclarations.GameTestDeclaration;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Writes the data VML derives from declarations: one {@code test_instance} per registered game test,
 * in the format of the game's own {@code minecraft:always_pass}. The directory is recreated on every
 * start under the game directory ({@code .vml/generated-pack}), so it can be inspected.
 */
final class GeneratedDataPack {

    private GeneratedDataPack() {}

    static Optional<Path> write(List<GameTestDeclaration> tests) throws IOException {
        Path root = Path.of(".vml", "generated-pack").toAbsolutePath();
        deleteRecursively(root);
        if (tests.isEmpty()) {
            return Optional.empty();
        }
        for (GameTestDeclaration test : tests) {
            Path file = root.resolve("data")
                    .resolve(test.id().namespace())
                    .resolve("test_instance")
                    .resolve(test.id().path() + ".json");
            Files.createDirectories(file.getParent());
            Files.writeString(file, """
                    {
                      "type": "minecraft:function",
                      "environment": "minecraft:default",
                      "function": "%s",
                      "max_ticks": %d,
                      "required": true,
                      "setup_ticks": 1,
                      "structure": "minecraft:empty"
                    }
                    """.formatted(test.id(), test.maxTicks()), StandardCharsets.UTF_8);
        }
        return Optional.of(root);
    }

    private static void deleteRecursively(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }
}
