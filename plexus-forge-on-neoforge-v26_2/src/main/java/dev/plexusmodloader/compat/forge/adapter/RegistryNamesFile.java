package dev.plexusmodloader.compat.forge.adapter;

import java.io.IOException;
import java.nio.file.CopyOption;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Reads and replaces a file that keeps the registered names of a world, for {@link MissingMappingsAdapter} (ADR-0051
 * 87). The class has no game type, so it is tested without the game.
 *
 * <p>A file that exists but cannot be read stops the world from loading, so the names in it are not lost: the adapter
 * would otherwise write a new file without them over the old one. A new file is written next to the old one first and
 * then moved over it, so a failed write keeps the old file whole.
 *
 * <p>Thread: stateless; the adapter uses it on the server thread before the levels load.
 */
final class RegistryNamesFile {

    /** Reads a file's content. */
    @FunctionalInterface
    interface Reader<T> {
        T read(Path file) throws IOException;
    }

    /** Writes content to a file. */
    @FunctionalInterface
    interface Writer<T> {
        void write(T content, Path file) throws IOException;
    }

    @FunctionalInterface
    interface Move {
        void move(Path source, Path target, CopyOption... options) throws IOException;
    }

    private RegistryNamesFile() {}

    /**
     * Reads {@code file}.
     *
     * @return the content, or empty when there is no such file
     * @throws IllegalStateException when the file cannot be inspected or read
     */
    static <T> Optional<T> read(Path file, Reader<T> reader) {
        return read(
                file, reader, path -> Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS));
    }

    static <T> Optional<T> read(Path file, Reader<T> reader, Reader<BasicFileAttributes> attributes) {
        try {
            BasicFileAttributes status;
            try {
                status = attributes.read(file);
            } catch (NoSuchFileException missing) {
                return Optional.empty();
            }
            if (!status.isRegularFile()) {
                throw new IOException("Expected a regular file at " + file);
            }
            return Optional.of(reader.read(file));
        } catch (IOException | RuntimeException e) {
            throw failure("Cannot read registered names from " + file + ". " + e.getMessage(), e);
        }
    }

    static IllegalStateException failure(String reason, Throwable cause) {
        return new IllegalStateException(
                "PLEXUS-COMPAT-321 Forge on NeoForge: " + reason
                        + " Back up the world before restarting. Keep level.dat and level.dat_old together with any"
                        + " registry files. Another launch can rotate away the only copy of the Forge names.",
                cause);
    }

    /** A first migration must preserve Forge's names before the game rotates level.dat_old again (ADR-0051 144). */
    static <T> void save(
            T content, Path file, Writer<T> writer, boolean hasForgeNames, boolean hasRecord, Consumer<String> log) {
        try {
            replace(content, file, writer);
        } catch (IOException | RuntimeException e) {
            if (hasForgeNames && !hasRecord) {
                throw failure("Cannot save the first registry snapshot to " + file + ".", e);
            }
            if (e instanceof RuntimeException unchecked) {
                throw unchecked;
            }
            log.accept("Forge on NeoForge: the registered names of this world could not be written to " + file + ": "
                    + e);
        }
    }

    /**
     * Replaces {@code file} with {@code content}: writes a file next to it, then moves that file over it.
     *
     * @throws IOException when the content cannot be written or moved; {@code file} then keeps what it had
     */
    static <T> void replace(T content, Path file, Writer<T> writer) throws IOException {
        replace(content, file, writer, Files::move);
    }

    static <T> void replace(T content, Path file, Writer<T> writer, Move move) throws IOException {
        Path folder = file.toAbsolutePath().getParent();
        Files.createDirectories(folder);
        Path written = Files.createTempFile(folder, file.getFileName().toString(), ".tmp");
        try {
            writer.write(content, written);
            // A non-atomic retry could remove the original before the replacement fails.
            move.move(written, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException | Error failure) {
            try {
                Files.deleteIfExists(written);
            } catch (IOException | RuntimeException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }
}
