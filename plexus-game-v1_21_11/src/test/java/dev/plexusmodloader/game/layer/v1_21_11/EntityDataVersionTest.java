package dev.plexusmodloader.game.layer.v1_21_11;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.plexusmodloader.api.content.EntityDataKey;
import dev.plexusmodloader.api.content.EntityDataOptions;
import dev.plexusmodloader.api.resource.ResourceId;
import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.game.version.EventPublisher;
import dev.plexusmodloader.game.version.GameLaunchTarget;
import dev.plexusmodloader.game.version.layer.GameLayerContext;
import dev.plexusmodloader.game.version.layer.LoadedModCounts;
import dev.plexusmodloader.game.version.layer.NativeDeclarations;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Entity data is migrated once, also when its mod was missing or older for a while. */
class EntityDataVersionTest {

    /** Version 1 counted copper coins, version 2 counts silver ones: the migration divides by 100. */
    private static final EntityDataKey PURSE = purse(2);

    private Object contextBefore;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void rememberContext() throws ReflectiveOperationException {
        contextBefore = context().get(null);
    }

    @AfterEach
    void restoreContext() throws ReflectiveOperationException {
        context().set(null, contextBefore);
    }

    @Test
    void olderDataIsMigrated() throws ReflectiveOperationException {
        installed(List.of(PURSE));
        assertEquals(5, coins(loadAndSave(entity(500, 1))));
    }

    @Test
    void currentDataIsNotMigratedAgainAfterAStartWithoutItsMod() throws ReflectiveOperationException {
        installed(List.of(PURSE));
        assertEquals(500, coins(loadAndSave(entity(500, 2))));
        installed(List.of());
        CompoundTag withoutTheMod = loadAndSave(entity(500, 2));
        installed(List.of(PURSE));
        assertEquals(500, coins(loadAndSave(withoutTheMod)));
    }

    @Test
    void currentDataIsNotMigratedAgainAfterAStartWithAnOlderVersionOfItsMod() throws ReflectiveOperationException {
        installed(List.of(purse(1)));
        CompoundTag withTheOlderMod = loadAndSave(entity(500, 2));
        installed(List.of(PURSE));
        assertEquals(500, coins(loadAndSave(withTheOlderMod)));
    }

    private static EntityDataKey purse(int version) {
        return new EntityDataKey(
                ResourceId.of("my_mod", "purse"),
                EntityDataOptions.DEFAULT.withVersion(
                        version, (data, from) -> data.putInt("coins", data.getInt("coins", 0) / 100)));
    }

    private static Field context() throws ReflectiveOperationException {
        Field context = LayerState.class.getDeclaredField("context");
        context.setAccessible(true);
        return context;
    }

    /** What the installed Plexus mods declare. */
    private static void installed(List<EntityDataKey> keys) throws ReflectiveOperationException {
        ClassLoader loader = EntityDataVersionTest.class.getClassLoader();
        NativeDeclarations declarations = (NativeDeclarations) Proxy.newProxyInstance(
                loader,
                new Class<?>[] {NativeDeclarations.class},
                (proxy, method, args) -> method.getName().equals("entityData") ? keys : List.of());
        EventPublisher events = (EventPublisher) Proxy.newProxyInstance(
                loader, new Class<?>[] {EventPublisher.class}, (proxy, method, args) -> null);
        context()
                .set(
                        null,
                        new GameLayerContext(
                                GameSide.DEDICATED_SERVER,
                                GameLaunchTarget.DEDICATED_SERVER,
                                events,
                                List.of(),
                                declarations,
                                LoadedModCounts.NONE));
    }

    private static CompoundTag entity(int coins, int version) {
        CompoundTag purse = new CompoundTag();
        purse.putInt("coins", coins);
        purse.putInt("plexus_version", version);
        CompoundTag all = new CompoundTag();
        all.put("my_mod:purse", purse);
        CompoundTag entity = new CompoundTag();
        entity.put("plexus_entity_data", all);
        return entity;
    }

    /** One start of the game: the entity's save data is loaded and saved again. */
    private static CompoundTag loadAndSave(CompoundTag saved) throws ReflectiveOperationException {
        // An entity needs a level to be constructed; its data only needs the object.
        Field field = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
        field.setAccessible(true);
        Object unsafe = field.get(null);
        Entity entity = (Entity)
                unsafe.getClass().getMethod("allocateInstance", Class.class).invoke(unsafe, ItemEntity.class);
        EntityData.load(entity, TagValueInput.create(ProblemReporter.DISCARDING, RegistryAccess.EMPTY, saved));
        TagValueOutput output = TagValueOutput.createWithoutContext(ProblemReporter.DISCARDING);
        EntityData.save(entity, output);
        return output.buildResult();
    }

    private static int coins(CompoundTag entity) {
        return entity.getCompoundOrEmpty("plexus_entity_data")
                .getCompoundOrEmpty("my_mod:purse")
                .getIntOr("coins", -1);
    }
}
