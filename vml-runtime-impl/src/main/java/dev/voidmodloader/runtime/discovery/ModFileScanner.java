package dev.voidmodloader.runtime.discovery;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.jar.JarFile;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;

/**
 * Finds mod jars and classifies them by loader. Only the jars' metadata files are read; no class is
 * loaded during discovery.
 */
public final class ModFileScanner {

    /**
     * Scans {@code modsDirectory} (non-recursive, {@code *.jar} only, sorted by file name for a
     * deterministic order) and then {@code extraJars}.
     */
    public List<DiscoveredModFile> scan(Path modsDirectory, List<Path> extraJars) {
        List<Path> jars = new ArrayList<>();
        if (Files.isDirectory(modsDirectory)) {
            try (Stream<Path> files = Files.list(modsDirectory)) {
                files.filter(file -> file.getFileName().toString().endsWith(".jar"))
                        .filter(Files::isRegularFile)
                        .sorted()
                        .forEach(jars::add);
            } catch (IOException e) {
                throw new UncheckedIOException("Failed to list mods directory " + modsDirectory, e);
            }
        }
        jars.addAll(extraJars);
        return jars.stream().map(ModFileScanner::classify).toList();
    }

    static DiscoveredModFile classify(Path jar) {
        try (JarFile jarFile = new JarFile(jar.toFile())) {
            for (ModFileKind kind : ModFileKind.values()) {
                if (kind == ModFileKind.UNKNOWN) {
                    continue;
                }
                ZipEntry entry = jarFile.getEntry(kind.metadataPath());
                if (entry == null) {
                    continue;
                }
                Optional<String> nativeMetadata = Optional.empty();
                if (kind == ModFileKind.VML_NATIVE) {
                    try (InputStream input = jarFile.getInputStream(entry)) {
                        nativeMetadata = Optional.of(new String(input.readAllBytes(), StandardCharsets.UTF_8));
                    }
                }
                return new DiscoveredModFile(jar, kind, nativeMetadata);
            }
            return new DiscoveredModFile(jar, ModFileKind.UNKNOWN, Optional.empty());
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read mod jar " + jar, e);
        }
    }
}
