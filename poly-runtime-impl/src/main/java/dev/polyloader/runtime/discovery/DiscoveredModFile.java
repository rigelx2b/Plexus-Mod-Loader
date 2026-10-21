package dev.polyloader.runtime.discovery;

import java.nio.file.Path;
import java.util.Optional;

/**
 * A jar found during discovery.
 *
 * @param path location of the jar
 * @param kind the loader it targets
 * @param nativeMetadataJson contents of {@code poly.mod.json}, present only for {@link ModFileKind#POLY_NATIVE}
 * @param detail why the jar was classified as it was, for {@link ModFileKind#UNREADABLE} (the read error) and
 *     {@link ModFileKind#FML_LIBRARY} (the {@code FMLModType}); empty otherwise
 */
public record DiscoveredModFile(
        Path path, ModFileKind kind, Optional<String> nativeMetadataJson, Optional<String> detail) {

    public DiscoveredModFile(Path path, ModFileKind kind, Optional<String> nativeMetadataJson) {
        this(path, kind, nativeMetadataJson, Optional.empty());
    }
}
