package dev.polyloader.runtime.discovery;

import java.nio.file.Path;
import java.util.Optional;

/**
 * A jar found during discovery.
 *
 * @param path location of the jar
 * @param kind the loader it targets
 * @param nativeMetadataJson contents of {@code poly.mod.json}, present only for {@link ModFileKind#POLY_NATIVE}
 */
public record DiscoveredModFile(Path path, ModFileKind kind, Optional<String> nativeMetadataJson) {}
