package dev.voidmodloader.devtools.gradle.minecraft;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.gradle.api.GradleException;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.tasks.Input;
import org.gradle.work.DisableCachingByDefault;

/**
 * Boots the dedicated server through VML in a throwaway directory without an accepted EULA. Vanilla
 * initialises its registries ({@code Bootstrap.bootStrap()}) and then stops at the EULA check, which
 * exercises VML discovery, transformation planning, class loading, and mod entrypoints end to end
 * without accepting the EULA for the user. The task fails unless every expected log line appears.
 */
@DisableCachingByDefault(because = "Runs the game")
public abstract class ServerBootSmokeTestTask extends RunMinecraftTask {

    /** Substrings that must each appear in the server output. */
    @Input
    public abstract ListProperty<String> getExpectedOutput();

    @Override
    public void exec() {
        Path runDirectory = getRunDirectory().get().getAsFile().toPath();
        deleteRecursively(runDirectory);

        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        setStandardOutput(new TeeOutputStream(System.out, captured));
        setErrorOutput(new TeeOutputStream(System.err, captured));
        super.exec();

        String output = captured.toString(StandardCharsets.UTF_8);
        writeString(runDirectory.resolve("smoke-test-output.log"), output);
        List<String> missing = getExpectedOutput().get().stream()
                .filter(expected -> !output.contains(expected))
                .toList();
        if (!missing.isEmpty()) {
            throw new GradleException("Server boot smoke test did not log: " + missing + ". Full output: "
                    + runDirectory.resolve("smoke-test-output.log"));
        }
        getLogger()
                .lifecycle(
                        "Server boot smoke test passed ({} expected log lines found)",
                        getExpectedOutput().get().size());
    }

    private static void deleteRecursively(Path directory) {
        if (!Files.exists(directory)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to clean " + directory, e);
        }
    }

    private static void writeString(Path file, String content) {
        try {
            Files.writeString(file, content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static final class TeeOutputStream extends OutputStream {
        private final OutputStream first;
        private final OutputStream second;

        TeeOutputStream(OutputStream first, OutputStream second) {
            this.first = first;
            this.second = second;
        }

        @Override
        public void write(int b) throws IOException {
            first.write(b);
            second.write(b);
        }

        @Override
        public void write(byte[] bytes, int offset, int length) throws IOException {
            first.write(bytes, offset, length);
            second.write(bytes, offset, length);
        }

        @Override
        public void flush() throws IOException {
            first.flush();
            second.flush();
        }
    }
}
