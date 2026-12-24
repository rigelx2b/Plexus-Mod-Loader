package dev.plexusmodloader.game.layer.v1_20_1;

import dev.plexusmodloader.game.version.layer.ModResourcePack;
import dev.plexusmodloader.game.version.layer.WorldBackupCheck;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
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

    private WorldBackups() {}

    static void beforeLoading(MinecraftServer server) {
        LayerState.context().ifPresent(context -> {
            Map<String, String> plexusMods = new TreeMap<>();
            for (ModResourcePack pack : context.resourcePacks()) {
                plexusMods.put(pack.modId(), pack.version());
            }
            try {
                LevelStorageSource.LevelStorageAccess storage = storage(server);
                new WorldBackupCheck(
                                server.getWorldPath(LevelResource.ROOT),
                                storage.getLevelId(),
                                source(storage).getBackupPath(),
                                POLICY,
                                LOG)
                        .beforeLoading(plexusMods, context.modCounts().mods(), storage::makeWorldBackup);
            } catch (IOException | ReflectiveOperationException e) {
                LOGGER.error("[Plexus Mod Loader] PLEXUS-BACKUP-001 world backup check failed; loading continues", e);
            }
        });
    }

    private static LevelStorageSource.LevelStorageAccess storage(MinecraftServer server)
            throws ReflectiveOperationException {
        Field field = MinecraftServer.class.getDeclaredField("storageSource");
        field.setAccessible(true);
        return (LevelStorageSource.LevelStorageAccess) field.get(server);
    }

    /** The source that opened {@code storage}: 1.20.1 has no {@code parent()}, only the inner class's outer field. */
    private static LevelStorageSource source(LevelStorageSource.LevelStorageAccess storage)
            throws ReflectiveOperationException {
        for (Field field : LevelStorageSource.LevelStorageAccess.class.getDeclaredFields()) {
            if (field.getType() == LevelStorageSource.class) {
                field.setAccessible(true);
                return (LevelStorageSource) field.get(storage);
            }
        }
        throw new NoSuchFieldException("LevelStorageAccess has no field of type LevelStorageSource");
    }
}
