package dev.plexusmodloader.game.layer.v1_21_11;

import dev.plexusmodloader.game.version.layer.ModResourcePack;
import dev.plexusmodloader.game.version.layer.WorldBackupCheck;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource.LevelStorageAccess;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Backs up a world before it loads without mods it had last time, or with Plexus mods at other versions, when the
 * policy in {@code config/plexus/backups.properties} allows it (the default). {@link WorldBackupCheck} decides; backups
 * use the game's own world backup (a zip in the {@code backups} directory, as from the Edit World screen).
 */
final class WorldBackups {

    private static final Logger LOGGER = LoggerFactory.getLogger("Plexus Mod Loader");
    private static final Path POLICY = Path.of("config", "plexus", "backups.properties");

    private static final WorldBackupCheck.Log LOG = new WorldBackupCheck.Log() {
        @Override
        public void info(String line) {
            LOGGER.info("[Plexus Mod Loader] {}", line);
        }

        @Override
        public void warn(String line) {
            LOGGER.warn("[Plexus Mod Loader] {}", line);
        }
    };

    /** The opened world that was checked last: each time a world is opened, it is checked once. */
    private static WeakReference<LevelStorageAccess> checked = new WeakReference<>(null);

    private WorldBackups() {}

    /**
     * Before the game's first write to a world it opens: a later backup would hold what the game and other loaders wrote
     * without the missing mods. Later calls for the same opened world do nothing.
     *
     * @throws IllegalStateException {@code PLEXUS-BACKUP-002} when the world must not be opened ({@link WorldBackupCheck})
     */
    static synchronized void beforeFirstWrite(LevelStorageAccess world) {
        if (checked.get() == world) {
            return;
        }
        checked = new WeakReference<>(world);
        LayerState.context().ifPresent(context -> {
            Map<String, String> plexusMods = new TreeMap<>();
            for (ModResourcePack pack : context.resourcePacks()) {
                plexusMods.put(pack.modId(), pack.version());
            }
            try {
                new WorldBackupCheck(world.getLevelPath(LevelResource.ROOT), POLICY, LOG)
                        .beforeLoading(plexusMods, context.modCounts().mods(), world::makeWorldBackup);
            } catch (IOException e) {
                LOGGER.error("[Plexus Mod Loader] PLEXUS-BACKUP-001 world backup check failed; loading continues", e);
            }
        });
    }

    /** Before the levels are created: checks a world that was opened without the writes above (the game test server's). */
    static void beforeLoading(MinecraftServer server) {
        LevelStorageAccess world;
        try {
            Field field = MinecraftServer.class.getDeclaredField("storageSource");
            field.setAccessible(true);
            world = (LevelStorageAccess) field.get(server);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("MinecraftServer.storageSource cannot be read", e);
        }
        beforeFirstWrite(world);
    }
}
