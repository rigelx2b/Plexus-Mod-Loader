package dev.plexusmodloader.game.layer.v1_21_11;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import dev.plexusmodloader.api.data.DataTree;
import dev.plexusmodloader.api.resource.ResourceId;
import dev.plexusmodloader.api.world.StorageOptions;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

class OperationsTest {

    private static final ResourceId ID = ResourceId.of("demo", "info");

    @Test
    void olderStorageIsMigratedAndTheVersionKeyStaysHidden() {
        StorageOptions options = StorageOptions.DEFAULT.withVersion(2, (data, from) -> {
            data.putString("motd", data.getString("message", ""));
            data.remove("message");
            data.putInt("migrations", data.getInt("migrations", 0) + 1);
        });
        CompoundTag saved = new CompoundTag();
        saved.putString("message", "hello");
        saved.putInt(WorldServices.VERSION_KEY, 1);

        DataTree loaded = WorldServices.load(saved, ID, options);
        assertEquals("hello", loaded.getString("motd", ""));
        assertFalse(loaded.has(WorldServices.VERSION_KEY), "mods never see the version key");

        CompoundTag written = WorldServices.save(loaded, options, 1);
        assertEquals(2, written.getIntOr(WorldServices.VERSION_KEY, 0));
        DataTree again = WorldServices.load(written, ID, options);
        assertEquals(1, again.getInt("migrations", 0), "current data is not migrated again");
    }

    @Test
    void storageOfANewerVersionKeepsThatVersion() {
        StorageOptions older = StorageOptions.DEFAULT.withVersion(1, (data, from) -> {});
        CompoundTag saved = new CompoundTag();
        saved.putInt(WorldServices.VERSION_KEY, 2);

        DataTree loaded = WorldServices.load(saved, ID, older);
        CompoundTag written = WorldServices.save(loaded, older, WorldServices.savedVersion(saved));
        assertEquals(2, written.getIntOr(WorldServices.VERSION_KEY, 0), "the newer mod must not migrate it again");
    }
}
