package dev.plexusmodloader.game.version.layer;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.io.ByteArrayInputStream;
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
 * other versions, when the policy file allows it (the default). The game layer hands over the world's folder and the
 * game's own backup function; everything else is the same for every Minecraft version.
 *
 * <p>A world that mods are missing from is not opened without its backup: the game would write it back without their
 * blocks, items and entities. A new world has nothing to lose, and a player who turned backups off has decided.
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
 * <p>A record that is damaged or cannot be read does not say that there were no mods: the world counts as one that mods
 * are missing from.
 *
 * <p>Thread: the one that opens the world, before the game first writes to it.
 */
@ApiStability(StabilityLevel.INTERNAL)
public final class WorldBackupCheck {

    private static final String ON_MOD_CHANGE = "backup-on-mod-change";
    /** The game writes the zip under its final name and does not delete it when that fails. */
    private static final String UNFINISHED_ZIP = "The failed backup may have left an unfinished zip in the backups"
            + " folder: do not rely on the newest one there, and delete it once you have a good backup.";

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
        // The game gives its folder as "<world>/.", which has no name.
        this.world = world.toAbsolutePath().normalize();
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
     * @throws IOException if a record could not be written, or the backup of a world whose Plexus mods only changed
     *     version; then the old versions stay in the record, so the next load tries again, and new mods are added to it
     * @throws IllegalStateException if the world must not be opened ({@code PLEXUS-BACKUP-002}): mods are missing, or it
     *     cannot be told whether they are, and there is no backup
     */
    public void beforeLoading(Map<String, String> plexusMods, List<ModListEntry> mods, WorldBackup backup)
            throws IOException {
        List<String> missing = new ArrayList<>();
        List<String> updated = List.of();
        Map<String, String> updatedFrom = Map.of();
        try {
            Map<String, String> previous = read(plexusModRecord);
            updatedFrom = previous;
            missing.addAll(missingPlexusMods(previous, plexusMods));
            updated = updatedPlexusMods(previous, plexusMods);
        } catch (IOException e) {
            missing.add("unknown Plexus mods: " + e);
        }
        try {
            if (mayExist(otherModRecord) || mayExist(unfinished(otherModRecord))) {
                missing.addAll(missingMods(read(otherModRecord), mods));
            } else if (wasPlayedBefore()) {
                missing.addAll(notLoadedMods(mods));
            }
        } catch (IOException e) {
            missing.add("unknown mods of other loaders: " + e);
        }
        List<String> changes = Stream.concat(missing.stream(), updated.stream()).toList();
        if (!changes.isEmpty()) {
            if (backupsAreOn()) {
                try {
                    backUp(backup, missing, changes);
                } catch (IOException e) {
                    // The world loads, so mods that are new in it must be known the next time.
                    record(withVersionsOf(updatedFrom, plexusMods), mods, e);
                    throw e;
                }
            } else {
                log.warn("The world's mods changed " + changes + "; backups are off in " + policyFile);
            }
        }
        record(plexusMods, mods, null);
    }

    /**
     * Writes both records, the second also when the first fails.
     *
     * @param earlier what already went wrong, which failures are added to, or null to throw them
     */
    private void record(Map<String, String> plexusMods, List<ModListEntry> mods, IOException earlier)
            throws IOException {
        IOException failure = earlier;
        try {
            write(plexusModRecord, plexusMods, "Mods this world was last loaded with (written by Plexus Mod Loader)");
        } catch (IOException e) {
            failure = with(failure, e);
        }
        try {
            write(
                    otherModRecord,
                    otherLoadedMods(mods),
                    "Other loaders' mods this world was last loaded with (written by Plexus Mod Loader)");
        } catch (IOException e) {
            failure = with(failure, e);
        }
        if (earlier == null && failure != null) {
            throw failure;
        }
    }

    private static IOException with(IOException first, IOException next) {
        if (first == null) {
            return next;
        }
        first.addSuppressed(next);
        return first;
    }

    /** {@code plexusMods}, with the versions in {@code previous} of those that are in both. */
    private static Map<String, String> withVersionsOf(Map<String, String> previous, Map<String, String> plexusMods) {
        Map<String, String> entries = new TreeMap<>(plexusMods);
        entries.replaceAll((modId, version) -> previous.getOrDefault(modId, version));
        return entries;
    }

    private void backUp(WorldBackup backup, List<String> missing, List<String> changes) throws IOException {
        long size;
        try {
            size = backup.make();
        } catch (IOException | RuntimeException e) {
            if (missing.isEmpty()) {
                throw new IOException(
                        "the world could not be backed up before loading it with changed mods " + changes + ". "
                                + UNFINISHED_ZIP,
                        e);
            }
            throw new IllegalStateException(
                    "PLEXUS-BACKUP-002 The world " + world.getFileName()
                            + " was not opened: mods it was last loaded with"
                            + " are missing or unknown " + missing + " and it could not be backed up first (" + e
                            + "). Opening it"
                            + " would remove their blocks, items and entities. Put the mods back, or free disk space and"
                            + " check that the backups folder can be written, then open it again. To open it without a"
                            + " backup, copy the world folder yourself and set " + ON_MOD_CHANGE + "=false in "
                            + policyFile + ". " + UNFINISHED_ZIP,
                    e);
        }
        log.info("Backed up the world before loading it with changed mods " + changes + " (" + size
                + " bytes); delete backups you no longer need yourself");
    }

    /** Whether the player wants backups: on unless the settings say {@code false}; a mistake must not cost a backup. */
    private boolean backupsAreOn() {
        try {
            String value = policy().getProperty(ON_MOD_CHANGE, "true").trim();
            if (value.equalsIgnoreCase("false")) {
                return false;
            }
            if (!value.equalsIgnoreCase("true")) {
                log.warn(ON_MOD_CHANGE + "=" + value + " in " + policyFile
                        + " is neither true nor false; backups are on");
            }
            return true;
        } catch (IOException e) {
            log.warn(policyFile + " cannot be read or written (" + e + "); backups are on");
            return true;
        }
    }

    /** Plexus mods the world was last loaded with that are not loaded now, as {@code id old->removed}. */
    static List<String> missingPlexusMods(Map<String, String> previous, Map<String, String> current) {
        List<String> missing = new ArrayList<>();
        previous.forEach((modId, version) -> {
            if (!current.containsKey(modId)) {
                missing.add(modId + " " + version + "->removed");
            }
        });
        return missing;
    }

    /**
     * Plexus mods at another version than the world was last loaded with, as {@code id old->new}. New mods are not a
     * change: they cannot break existing data.
     */
    static List<String> updatedPlexusMods(Map<String, String> previous, Map<String, String> current) {
        List<String> updated = new ArrayList<>();
        previous.forEach((modId, version) -> {
            String now = current.get(modId);
            if (now != null && !now.equals(version)) {
                updated.add(modId + " " + version + "->" + now);
            }
        });
        return updated;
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
        return mayExist(plexusModRecord)
                || mayExist(world.resolve("region"))
                || mayExist(world.resolve(Path.of("dimensions", "minecraft", "overworld", "region")));
    }

    /** Whether the file is there or that cannot be told, for example without permission to look into its folder. */
    private static boolean mayExist(Path file) {
        return !Files.notExists(file);
    }

    private Properties policy() throws IOException {
        if (mayExist(policyFile)) {
            return load(Files.newInputStream(policyFile), policyFile);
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

    /**
     * The mods in {@code record}; none when there is no record.
     *
     * @throws IOException if it cannot be told which mods it had: it cannot be read, or it is damaged. Every record ends
     *     with a line break, so an empty or cut off file is not one that says "no mods"
     */
    private static Map<String, String> read(Path record) throws IOException {
        Map<String, String> entries = new TreeMap<>();
        if (mayExist(unfinished(record))) {
            throw new IOException(record + " is out of date: " + unfinished(record) + " was not finished");
        }
        if (!mayExist(record)) {
            return entries;
        }
        byte[] content = Files.readAllBytes(record);
        if (content.length == 0 || content[content.length - 1] != '\n') {
            throw new IOException(record + " is damaged: it is empty or cut off");
        }
        for (byte letter : content) {
            if (letter == 0) {
                throw new IOException(record + " is damaged: it has zero bytes");
            }
        }
        load(new ByteArrayInputStream(content), record)
                .forEach((key, value) -> entries.put(key.toString(), value.toString()));
        return entries;
    }

    private static Properties load(InputStream input, Path file) throws IOException {
        Properties properties = new Properties();
        try (input) {
            properties.load(input);
        } catch (IllegalArgumentException e) {
            // Properties.load: a malformed Unicode escape.
            throw new IOException(file + " is damaged: " + e.getMessage(), e);
        }
        return properties;
    }

    /** What {@link #write} writes first. It is left when that fails, and says that the record is out of date. */
    private static Path unfinished(Path record) {
        return record.resolveSibling(record.getFileName() + ".tmp");
    }

    private static void write(Path record, Map<String, String> entries, String comment) throws IOException {
        Files.createDirectories(record.getParent());
        Properties properties = new Properties();
        properties.putAll(entries);
        // A crash while writing must not leave a record without mods, which would read as "nothing changed".
        Path temporary = unfinished(record);
        try (OutputStream output = Files.newOutputStream(temporary)) {
            properties.store(output, comment);
        }
        Files.move(temporary, record, StandardCopyOption.REPLACE_EXISTING);
    }
}
