package dev.voidmodloader.runtime.discovery;

import dev.voidmodloader.api.runtime.GameSide;
import dev.voidmodloader.compat.bridge.BridgeAssessment;
import dev.voidmodloader.compat.bridge.ModLoaderBridge;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.ServiceLoader;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;

/**
 * Hands jars built for other loaders to the matching {@link ModLoaderBridge} (design doc §11 step 5).
 * Bridges are optional: without one, the jar is reported as blocked by the caller.
 */
public final class ForeignModResolver {

    /**
     * A foreign mod and the bridge that assessed it.
     *
     * @param jar the mod jar
     * @param bridge the bridge for its loader
     * @param assessment the bridge's verdict
     */
    public record ForeignMod(Path jar, ModLoaderBridge bridge, BridgeAssessment assessment) {}

    private final List<ModLoaderBridge> bridges = new ArrayList<>();

    public ForeignModResolver(ClassLoader bridgeClassLoader) {
        ServiceLoader.load(ModLoaderBridge.class, bridgeClassLoader).forEach(bridges::add);
    }

    /** Loader names of the installed bridges, for diagnostics. */
    public List<String> bridgeNames() {
        return bridges.stream().map(ModLoaderBridge::loaderName).toList();
    }

    /** Assesses {@code file}, or returns empty when no installed bridge handles its loader. */
    public Optional<ForeignMod> assess(DiscoveredModFile file, GameSide side) {
        for (ModLoaderBridge bridge : bridges) {
            if (bridge.metadataPath().equals(file.kind().metadataPath())) {
                String metadata = readEntry(file.path(), bridge.metadataPath());
                return Optional.of(new ForeignMod(file.path(), bridge, bridge.assess(metadata, side)));
            }
        }
        return Optional.empty();
    }

    private static String readEntry(Path jar, String entryName) {
        try (JarFile jarFile = new JarFile(jar.toFile())) {
            ZipEntry entry = jarFile.getEntry(entryName);
            try (InputStream input = jarFile.getInputStream(entry)) {
                return new String(input.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read " + entryName + " from " + jar, e);
        }
    }
}
