package dev.plexusmodloader.installer;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Writes a Prism Launcher instance ZIP ({@code install-prism}, ADR-0062): the {@link PrismInstanceFiles} at the ZIP's
 * root, which Prism Launcher's "Import" recognises by {@code instance.cfg}. The ZIP holds no Minecraft file; the
 * player's launcher downloads Minecraft, and the Plexus Mod Loader jars from their public repositories.
 *
 * <p>Only Minecraft 26.1 and later. A version before 26.1 needs its game jar remapped to Mojang's names (ADR-0019), which
 * a launcher instance cannot do yet, so it fails before anything is written.
 */
final class PrismInstanceExporter {

    static final String INSTANCE_CONFIG = "instance.cfg";
    static final String COMPONENT_LIST = "mmc-pack.json";
    static final String COMPONENT = patch(PrismInstanceFiles.COMPONENT_UID);

    /** Every entry gets this time, so the same installer and version give the same bytes. */
    private static final FileTime ENTRY_TIME = FileTime.from(Instant.parse("2026-01-01T00:00:00Z"));

    private final InstallerPayload payload;

    PrismInstanceExporter(InstallerPayload payload) {
        this.payload = payload;
    }

    /** The payload's versions an instance can run: those from 26.1 on, in the payload's order. */
    List<String> supportedVersions() {
        return payload.minecraftVersions().stream()
                .filter(version -> !ClientGameRemap.isObfuscated(version))
                .toList();
    }

    /**
     * Writes the instance ZIP for {@code minecraftVersion} to {@code output}, replacing a file that is there. The ZIP is
     * written next to it first and moved into place, so a failed export leaves no half-written ZIP.
     *
     * @throws InstallerException when the version is not one the export supports, or {@code output} is a folder
     * @throws IOException when the file cannot be written
     */
    void export(String minecraftVersion, Path output, Consumer<String> progress)
            throws InstallerException, IOException {
        checkVersion(minecraftVersion);
        Path target = output.toAbsolutePath().normalize();
        if (Files.isDirectory(target)) {
            throw new InstallerException(target + " is a folder; give the path of the ZIP file to write");
        }
        Path folder = target.getParent();
        Files.createDirectories(folder);
        PrismInstanceFiles files = PrismInstanceFiles.of(payload, minecraftVersion);
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put(INSTANCE_CONFIG, files.instanceConfig());
        entries.put(COMPONENT_LIST, files.componentList());
        entries.put(COMPONENT, files.component());
        files.markers().forEach((uid, text) -> entries.put(patch(uid), text));
        Path partial = Files.createTempFile(folder, target.getFileName().toString(), ".partial");
        try {
            try (OutputStream out = Files.newOutputStream(partial);
                    ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
                for (Map.Entry<String, String> entry : entries.entrySet()) {
                    ZipEntry zipEntry = new ZipEntry(entry.getKey());
                    zipEntry.setLastModifiedTime(ENTRY_TIME);
                    zip.putNextEntry(zipEntry);
                    zip.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                    zip.closeEntry();
                }
            }
            Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(partial);
        }
        progress.accept("Wrote the Prism Launcher instance " + target);
    }

    /** Where Prism reads the component with {@code uid} from. */
    static String patch(String uid) {
        return "patches/" + uid + ".json";
    }

    private void checkVersion(String minecraftVersion) throws InstallerException {
        List<String> supported = supportedVersions();
        if (supported.contains(minecraftVersion)) {
            return;
        }
        String reason = payload.minecraftVersions().contains(minecraftVersion)
                ? " Minecraft " + minecraftVersion + " needs its game jar remapped to Mojang's names, which a Prism"
                        + " Launcher instance cannot do yet; install it into the Minecraft Launcher instead."
                : "";
        throw new InstallerException("The Prism Launcher export of Plexus Mod Loader " + payload.plexusVersion()
                + " does not support Minecraft " + minecraftVersion + "; it supports "
                + String.join(", ", supported) + "." + reason);
    }
}
