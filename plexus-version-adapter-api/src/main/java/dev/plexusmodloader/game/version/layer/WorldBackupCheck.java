package dev.plexusmodloader.game.version.layer;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Backs a world up before it loads without mods it was last loaded with, whatever their loader, or with Plexus mods at
 * other versions, when the policy file allows it (the default). The game layer hands over the world's folder and the
 * game's own backup function; everything else is the same for every Minecraft version.
 *
 * <p>No backup is ever deleted: a backup the player made has the same kind of name in the same directory, and a record of
 * which are whose could only be kept where it may be copied, edited or out of date.
 *
 * <p>Two files in {@code <world>/plexus/} remember the last load:
 *
 * <ul>
 *   <li>{@code mods.properties}: the Plexus mods and their versions
 *   <li>{@code other-mods.properties}: the installed mods of the other loaders that ran, as {@code <loader> <version>}.
 *       Plexus Mod Loader before 3.0.0 did not write it. A world without it that was played before is backed up when an
 *       installed mod is not loaded now, because that mod may have run the last time.
 * </ul>
 *
 * <p>Thread: the server thread, before the world's levels are created.
 */
@ApiStability(StabilityLevel.INTERNAL)
public final class WorldBackupCheck {

    private static final String ON_MOD_CHANGE = "backup-on-mod-change";

    /** The game's own backup of the world: a zip in the backup directory. */
    @FunctionalInterface
    public interface WorldBackup {

        /** Writes the backup and returns its size in bytes. */
        long make() throws IOException;
    }

    /** Where the lines about backups go: the game layer's log. */
    public interface Log {

        void info(String line);

        void warn(String line);
    }

    private final Path world;
    private final Path policyFile;
    private final Log log;
    private final Path plexusModRecord;
    private final Path otherModRecord;

    /**
     * @param world the world's folder
     * @param policyFile the player's settings; written with the defaults when it does not exist
     * @param log told what was backed up
     */
    public WorldBackupCheck(Path world, Path policyFile, Log log) {
        this.world = Objects.requireNonNull(world, "world");
        this.policyFile = Objects.requireNonNull(policyFile, "policyFile");
        this.log = Objects.requireNonNull(log, "log");
        Path records = world.resolve("plexus");
        this.plexusModRecord = records.resolve("mods.properties");
        this.otherModRecord = records.resolve("other-mods.properties");
    }

    /**
     * Backs the world up when its mods changed, and records the mods it loads with now.
     *
     * @param plexusMods the loaded Plexus mods' versions by mod ID
     * @param mods every mod of the launch, loaded or not ({@link LoadedModCounts#mods})
     * @param backup the game's backup of this world
     * @throws IOException if the backup or a record could not be written; the mods are not recorded when the backup
     *     failed, so the next load tries again
     */
    public void beforeLoading(Map<String, String> plexusMods, List<ModListEntry> mods, WorldBackup backup)
            throws IOException {
        List<String> changes = new ArrayList<>(plexusModChanges(read(plexusModRecord), plexusMods));
        if (Files.exists(otherModRecord)) {
            changes.addAll(missingMods(read(otherModRecord), mods));
        } else if (wasPlayedBefore()) {
            changes.addAll(notLoadedMods(mods));
        }
        if (!changes.isEmpty()) {
            if (Boolean.parseBoolean(policy().getProperty(ON_MOD_CHANGE, "true").trim())) {
                long size = backup.make();
                log.info("Backed up the world before loading it with changed mods " + changes + " (" + size
                        + " bytes); delete backups you no longer need yourself");
            } else {
                log.warn("The world's mods changed " + changes + "; backups are off in " + policyFile);
            }
        }
        write(plexusModRecord, plexusMods, "Mods this world was last loaded with (written by Plexus Mod Loader)");
        write(
                otherModRecord,
                otherLoadedMods(mods),
                "Other loaders' mods this world was last loaded with (written by Plexus Mod Loader)");
    }

    /**
     * Plexus mods that were removed or changed version since the world was last loaded, as {@code id old->new}. New
     * mods are not a change: they cannot break existing data.
     */
    static List<String> plexusModChanges(Map<String, String> previous, Map<String, String> current) {
        List<String> changes = new ArrayList<>();
        previous.forEach((modId, version) -> {
            String now = current.get(modId);
            if (now == null) {
                changes.add(modId + " " + version + "->removed");
            } else if (!now.equals(version)) {
                changes.add(modId + " " + version + "->" + now);
            }
        });
        return changes;
    }

    /**
     * Other loaders' mods the world was last loaded with that no loader runs now. Another version is not a change here:
     * large mod packs update some mod at almost every start.
     */
    static List<String> missingMods(Map<String, String> previous, List<ModListEntry> mods) {
        Set<String> loaded = new TreeSet<>();
        for (ModListEntry mod : mods) {
            if (mod.state() == ModListEntry.State.LOADED) {
                loaded.add(mod.id());
            }
        }
        List<String> missing = new ArrayList<>();
        previous.forEach((modId, version) -> {
            if (!loaded.contains(modId)) {
                missing.add(modId + " " + version + "->not loaded");
            }
        });
        return missing;
    }

    /** The installed mods the player is told are not loaded. */
    private static List<String> notLoadedMods(List<ModListEntry> mods) {
        return mods.stream()
                .filter(mod -> mod.state() == ModListEntry.State.NOT_LOADED)
                .map(mod -> mod.id() + "->not loaded")
                .toList();
    }

    /**
     * The other loaders' mods that run, as {@code <loader> <version>} by mod ID. Mods bundled in another mod's jar are
     * not recorded: they come and go with updates of that mod, which is recorded itself.
     */
    private static Map<String, String> otherLoadedMods(List<ModListEntry> mods) {
        Map<String, String> loaded = new TreeMap<>();
        for (ModListEntry mod : mods) {
            if (mod.state() == ModListEntry.State.LOADED
                    && !mod.bundled()
                    && !mod.loader().equals("Plexus")) {
                loaded.put(mod.id(), (mod.loader() + " " + mod.version()).trim());
            }
        }
        return loaded;
    }

    /** Whether the world has chunks or was loaded by Plexus Mod Loader before; false while it is being created. */
    private boolean wasPlayedBefore() {
        return Files.exists(plexusModRecord)
                || Files.isDirectory(world.resolve("region"))
                || Files.isDirectory(world.resolve(Path.of("dimensions", "minecraft", "overworld", "region")));
    }

    private Properties policy() throws IOException {
        if (Files.exists(policyFile)) {
            return load(policyFile);
        }
        if (policyFile.getParent() != null) {
            Files.createDirectories(policyFile.getParent());
        }
        Files.writeString(policyFile, """
                # Plexus Mod Loader world backups. When a world is about to load without mods it had last time, or with
                # Plexus mods at other versions, Plexus Mod Loader first saves a zip of it to the backups directory.
                # It never deletes a backup; delete those you no longer need yourself.
                %s=true
                """.formatted(ON_MOD_CHANGE));
        return new Properties();
    }

    private Map<String, String> read(Path record) throws IOException {
        Map<String, String> entries = new TreeMap<>();
        if (Files.exists(record)) {
            load(record).forEach((key, value) -> entries.put(key.toString(), value.toString()));
        }
        return entries;
    }

    /** The file's properties; none, with a warning, when it is damaged, so that a world still opens. */
    private Properties load(Path file) throws IOException {
        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(file)) {
            properties.load(input);
        } catch (IllegalArgumentException e) {
            // Properties.load: a malformed Unicode escape.
            log.warn(file + " cannot be read (" + e.getMessage() + "); using the defaults");
            return new Properties();
        }
        return properties;
    }

    private static void write(Path record, Map<String, String> entries, String comment) throws IOException {
        Files.createDirectories(record.getParent());
        Properties properties = new Properties();
        properties.putAll(entries);
        // A crash while writing must not leave a record without mods, which would read as "nothing changed".
        Path temporary = record.resolveSibling(record.getFileName() + ".tmp");
        try (OutputStream output = Files.newOutputStream(temporary)) {
            properties.store(output, comment);
        }
        Files.move(temporary, record, StandardCopyOption.REPLACE_EXISTING);
    }
}
