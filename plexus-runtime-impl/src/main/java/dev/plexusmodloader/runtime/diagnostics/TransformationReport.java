package dev.plexusmodloader.runtime.diagnostics;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.plexusmodloader.internal.transform.engine.TransformReportEntry;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Every class that was actually transformed during a run, in load order, with the applied rules,
 * the SHA-256 before and after, and whether the result came from the cache (design doc §5.10
 * "Transformation Report", §12.3). Written when the game exits.
 *
 * @param gameVersion Minecraft version
 * @param transformedClasses one entry per class Plexus Mod Loader's rules or access wideners changed
 * @param bridgeTransformedClasses one entry per class a loader bridge's transformer (Fabric's Mixin, class tweakers)
 *     changed in the game class loader; a Forge or NeoForge host applies its Mixins itself, so they are not listed
 */
public record TransformationReport(
        String gameVersion,
        List<TransformReportEntry> transformedClasses,
        List<BridgeTransformedClass> bridgeTransformedClasses) {

    /** File name inside the report directory. */
    public static final String FILE_NAME = "transformation-report.json";

    private static final Gson GSON =
            new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /**
     * A class a loader bridge's transformer changed (ADR-0055 point 3).
     *
     * @param className binary name
     * @param transformers the bridge transformers that changed it, such as {@code Mixin 0.17.5}
     * @param mixins the Mixin classes that merged methods into it ({@code @MixinMerged}); empty when the change left no
     *     such mark (a class tweaker, or a Mixin that only adds an interface or a field)
     * @param ownerModIds the mods whose files hold those Mixin classes, each once; a Mixin no indexed file holds adds
     *     none
     */
    public record BridgeTransformedClass(
            String className, List<String> transformers, List<String> mixins, List<String> ownerModIds) {

        public BridgeTransformedClass {
            transformers = transformers == null ? List.of() : List.copyOf(transformers);
            mixins = mixins == null ? List.of() : List.copyOf(mixins);
            ownerModIds = ownerModIds == null ? List.of() : List.copyOf(ownerModIds);
        }
    }

    public TransformationReport {
        transformedClasses = List.copyOf(transformedClasses);
        // A report written by an older version has no bridge entries.
        bridgeTransformedClasses = bridgeTransformedClasses == null ? List.of() : List.copyOf(bridgeTransformedClasses);
    }

    /** Writes the report to {@code directory}/{@value #FILE_NAME}. */
    public Path writeTo(Path directory) {
        Path file = directory.resolve(FILE_NAME);
        try {
            Files.createDirectories(directory);
            Files.writeString(file, GSON.toJson(this), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to write " + file, e);
        }
        return file;
    }

    /** Reads a report written by {@link #writeTo}. */
    public static TransformationReport read(Path file) {
        try {
            return GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), TransformationReport.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read " + file, e);
        }
    }
}
