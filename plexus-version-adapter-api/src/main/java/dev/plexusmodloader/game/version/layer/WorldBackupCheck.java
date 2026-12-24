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
import java.util.stream.Stream;

/**
 * Backs a world up before it loads without mods it was last loaded with, whatever their loader, or with Plexus mods at
 * other versions, when the policy file allows it (the default). The game layer hands over the world's paths and the
 * game's own backup function; everything else is the same for every Minecraft version.
 *
 * <p>Three files in {@code <world>/plexus/} remember the last load:
 *
 * <ul>
 *   <li>{@code mods.properties}: the Plexus mods and their versions
 *   <li>{@code other-mods.properties}: the installed mods of the other loaders that ran, as {@code <loader> <version>}.
 *       Plexus Mod Loader before 3.0.0 did not write it. A world without it that was played before is backed up when an
 *       installed mod is not loaded now, because that mod may have run the last time.
 *   <li>{@code backups.properties}: the backups made here, with the world folder's name. Only those are ever deleted: a
 *       backup the player made has the same kind of name in the same directory.
 * </ul>
 *
 * <p>Thread: the server thread, before the world's levels are created.
 */
@ApiStability(StabilityLevel.INTERNAL)
public final class WorldBackupCheck {

    private static final String ON_MOD_CHANGE = "backup-on-mod-change";
    private static final String KEEP = "max-backups-per-world";
    private static final int DEFAULT_KEEP = 10;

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
    private final String levelId;
    private final Path backupDirectory;
    private final Path policyFile;
    private final Log log;
    private final Path plexusModRecord;
    private final Path otherModRecord;
    private final Path backupRecord;

    /**
     * @param world the world's folder
     * @param levelId the world folder's name, as the game uses it in the names of backups
     * @param backupDirectory where the game writes backups of worlds
     * @param policyFile the player's settings; written with the defaults when it does not exist
     * @param log told what was backed up and deleted
     */
    public WorldBackupCheck(Path world, String levelId, Path backupDirectory, Path policyFile, Log log) {
        this.world = Objects.requireNonNull(world, "world");
        this.levelId = Objects.requireNonNull(levelId, "levelId");
        this.backupDirectory = Objects.requireNonNull(backupDirectory, "backupDirectory");
        this.policyFile = Objects.requireNonNull(policyFile, "policyFile");
        this.log = Objects.requireNonNull(log, "log");
        Path records = world.resolve("plexus");
        this.plexusModRecord = records.resolve("mods.properties");
        this.otherModRecord = records.resolve("other-mods.properties");
        this.backupRecord = records.resolve("backups.properties");
    }

    /**
     * Backs the world up when its mods changed, records the mods it loads with now, and deletes the oldest backups made
     * here beyond the player's limit.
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
        boolean backedUp = false;
        Properties policy = new Properties();
        if (!changes.isEmpty()) {
            policy = policy();
            if (Boolean.parseBoolean(policy.getProperty(ON_MOD_CHANGE, "true").trim())) {
                long size = backUp(backup);
                backedUp = true;
                log.info(
                        "Backed up the world before loading it with changed mods " + changes + " (" + size + " bytes)");
            } else {
                log.warn("The world's mods changed " + changes + "; backups are off in " + policyFile);
            }
        }
        write(plexusModRecord, plexusMods, "Mods this world was last loaded with (written by Plexus Mod Loader)");
        write(
                otherModRecord,
                otherLoadedMods(mods),
                "Other loaders' mods this world was last loaded with (written by Plexus Mod Loader)");
        if (backedUp) {
            prune(backupsToKeep(policy));
        }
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

    /** Makes the backup and records its file name. */
    private long backUp(WorldBackup backup) throws IOException {
        Set<String> before = backupNames();
        long size = backup.make();
        Set<String> made = backupNames();
        made.removeAll(before);
        // Anything but one new file means someone else wrote there too; then no file is known to be this backup, and an
        // unrecorded backup is kept.
        if (made.size() == 1) {
            Map<String, String> recorded = read(backupRecord);
            recorded.put(made.iterator().next(), levelId);
            writeBackupRecord(recorded);
        }
        return size;
    }

    /**
     * Deletes the oldest backups made here of the world folder {@code levelId} beyond {@code keep} (0 keeps all). A
     * folder copied from another world has that world's record, so the recorded folder name has to match too.
     */
    private void prune(int keep) throws IOException {
        if (keep <= 0) {
            return;
        }
        Map<String, String> recorded = read(backupRecord);
        // Only names that are in the directory now: a name from the record is never used as a path of its own.
        recorded.keySet().retainAll(backupNames());
        // File names start with the backup time, so name order is age order.
        List<String> own = recorded.entrySet().stream()
                .filter(entry -> entry.getValue().equals(levelId))
                .map(Map.Entry::getKey)
                .sorted()
                .toList();
        for (String old : own.subList(0, Math.max(0, own.size() - keep))) {
            Files.deleteIfExists(backupDirectory.resolve(old));
            recorded.remove(old);
            log.info("Deleted old world backup " + old);
        }
        writeBackupRecord(recorded);
    }

    private Set<String> backupNames() throws IOException {
        Set<String> names = new TreeSet<>();
        if (Files.isDirectory(backupDirectory)) {
            try (Stream<Path> files = Files.list(backupDirectory)) {
                files.map(file -> file.getFileName().toString())
                        .filter(name -> name.endsWith(".zip"))
                        .forEach(names::add);
            }
        }
        return names;
    }

    private int backupsToKeep(Properties policy) {
        String value = policy.getProperty(KEEP, "").trim();
        if (value.isEmpty()) {
            return DEFAULT_KEEP;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            log.warn(KEEP + " in " + policyFile + " is not a whole number: " + value + "; using " + DEFAULT_KEEP);
            return DEFAULT_KEEP;
        }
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
                %s=true
                # How many of these backups of each world to keep; older ones are deleted (0 keeps all). Backups you
                # make yourself are never deleted.
                %s=%d
                """.formatted(ON_MOD_CHANGE, KEEP, DEFAULT_KEEP));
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

    private void writeBackupRecord(Map<String, String> recorded) throws IOException {
        write(
                backupRecord,
                recorded,
                "Backups Plexus Mod Loader made of this world; only these are deleted when there are too many");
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
