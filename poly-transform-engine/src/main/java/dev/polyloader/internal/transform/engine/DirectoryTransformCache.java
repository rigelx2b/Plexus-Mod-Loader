package dev.polyloader.internal.transform.engine;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * File-system {@link TransformCache}. Each entry is {@code <digest>.polyclass}: a 32-byte SHA-256 of
 * the payload followed by the transformed class file. An entry whose checksum does not match (a
 * damaged or partially written file) is deleted and reported as a miss, so corruption can never feed
 * wrong bytes into the JVM (design doc §15.2). Writes go through a temporary file and an atomic move.
 */
public final class DirectoryTransformCache implements TransformCache {

    private static final int CHECKSUM_LENGTH = 32;

    private final Path directory;
    private final Consumer<String> warnings;

    /**
     * @param directory cache directory, created on first write
     * @param warnings receives a message for every damaged entry or failed write
     */
    public DirectoryTransformCache(Path directory, Consumer<String> warnings) {
        this.directory = directory;
        this.warnings = warnings;
    }

    @Override
    public Optional<byte[]> get(TransformCacheKey key) {
        Path entry = entryPath(key);
        if (!Files.isRegularFile(entry)) {
            return Optional.empty();
        }
        try {
            byte[] stored = Files.readAllBytes(entry);
            if (stored.length > CHECKSUM_LENGTH) {
                byte[] checksum = Arrays.copyOfRange(stored, 0, CHECKSUM_LENGTH);
                byte[] payload = Arrays.copyOfRange(stored, CHECKSUM_LENGTH, stored.length);
                if (Arrays.equals(checksum, sha256(payload))) {
                    return Optional.of(payload);
                }
            }
            warnings.accept("POLY-TRANSFORM-008 damaged cache entry for " + key.className() + " (" + entry
                    + ") was discarded; the class is transformed again");
            Files.deleteIfExists(entry);
        } catch (IOException e) {
            warnings.accept("POLY-TRANSFORM-008 unreadable cache entry for " + key.className() + ": " + e);
        }
        return Optional.empty();
    }

    @Override
    public void put(TransformCacheKey key, byte[] transformed) {
        Path entry = entryPath(key);
        try {
            Files.createDirectories(directory);
            Path temporary = Files.createTempFile(directory, key.digest(), ".tmp");
            try {
                Files.write(
                        temporary,
                        ByteBuffer.allocate(CHECKSUM_LENGTH + transformed.length)
                                .put(sha256(transformed))
                                .put(transformed)
                                .array());
                Files.move(temporary, entry, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException e) {
            warnings.accept("POLY-TRANSFORM-009 could not write cache entry for " + key.className() + ": " + e);
        }
    }

    Path entryPath(TransformCacheKey key) {
        return directory.resolve(key.digest() + ".polyclass");
    }

    private static byte[] sha256(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
