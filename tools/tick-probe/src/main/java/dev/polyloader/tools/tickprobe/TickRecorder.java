package dev.polyloader.tools.tickprobe;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Collects the duration of every timed call. Wrapped methods call {@link #record(long)}; the agent
 * writes the durations, one nanosecond value per line, when the JVM exits. The agent puts this class
 * on the boot class path so every class loader, PolyLoader's game class loader included, sees the same
 * one.
 */
public final class TickRecorder {

    private static long[] durations = new long[1 << 16];
    private static int count;

    private TickRecorder() {}

    /** Records the time since {@code startNanos} ({@link System#nanoTime()}). */
    public static synchronized void record(long startNanos) {
        long duration = System.nanoTime() - startNanos;
        if (count == durations.length) {
            durations = Arrays.copyOf(durations, durations.length * 2);
        }
        durations[count++] = duration;
    }

    /** The durations recorded so far, in call order. */
    public static synchronized long[] durations() {
        return Arrays.copyOf(durations, count);
    }

    /** Writes the durations to {@code file}, one per line. */
    public static void write(Path file) throws IOException {
        long[] snapshot = durations();
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            for (long duration : snapshot) {
                writer.write(Long.toString(duration));
                writer.write('\n');
            }
        }
    }
}
