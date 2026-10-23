package dev.polymodloader.tools.tickprobe;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;

/**
 * Collects the duration of every timed call. Wrapped methods call {@link #record(long)}; the agent
 * writes the durations since the last {@link #mark()}, one nanosecond value per line, when it is told
 * to or when the JVM exits. The agent puts this class on the boot class path so every class loader,
 * Poly Mod Loader's game class loader included, sees the same one.
 */
public final class TickRecorder {

    private static long[] durations = new long[1 << 16];
    private static int count;
    private static int markedAt;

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

    /** Makes {@link #write(Path)} leave out every call recorded so far; returns how many that is. */
    public static synchronized int mark() {
        markedAt = count;
        return markedAt;
    }

    /** The durations recorded since the last {@link #mark()}, or since the start. */
    public static synchronized long[] durationsSinceMark() {
        return Arrays.copyOfRange(durations, markedAt, count);
    }

    /**
     * Writes the durations since the last {@link #mark()} to {@code file}, one per line, and returns
     * how many were written. The file appears complete or not at all: it is written beside the target
     * and then moved into place.
     */
    public static int write(Path file) throws IOException {
        long[] snapshot = durationsSinceMark();
        Path target = file.toAbsolutePath();
        Path parent = target.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path partial = target.resolveSibling(target.getFileName() + ".partial");
        try (Writer writer = Files.newBufferedWriter(partial, StandardCharsets.UTF_8)) {
            for (long duration : snapshot) {
                writer.write(Long.toString(duration));
                writer.write('\n');
            }
        }
        Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        return snapshot.length;
    }
}
