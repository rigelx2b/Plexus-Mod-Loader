package dev.plexusmodloader.compat.forge.adapter;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;

/**
 * Forge's events that set up entity types, from NeoForge's on the mod bus (ADR-0051 169): the default attributes of living
 * entities and the rules for where mobs spawn. Forge's spawn event starts from the rules NeoForge's holds so far, so that
 * {@code AND} and {@code OR} join them; only the entity types Forge mods named are handed back.
 *
 * <p>Thread: the mod loading thread NeoForge posts on.
 */
public final class EntitySetupAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        host.mod()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent.class,
                        EntitySetupAdapter::attributes);
        host.mod()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        RegisterSpawnPlacementsEvent.class,
                        EntitySetupAdapter::spawnPlacements);
    }

    private static void attributes(net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent event) {
        Map<EntityType<? extends LivingEntity>, AttributeSupplier> created = new HashMap<>();
        EntityAttributeCreationEvent.BUS.post(new EntityAttributeCreationEvent(created));
        created.forEach(event::put);
    }

    private static void spawnPlacements(RegisterSpawnPlacementsEvent event) {
        if (!SpawnPlacementRegisterEvent.BUS.hasListeners()) {
            return;
        }
        Map<EntityType<?>, SpawnPlacementRegisterEvent.MergedSpawnPredicate<?>> forge = new HashMap<>();
        Map<?, ?> neoForge = (Map<?, ?>) read(event, "map");
        neoForge.forEach((type, merged) ->
                forge.put((EntityType<?>) type, copy((RegisterSpawnPlacementsEvent.MergedSpawnPredicate<?>) merged)));
        SpawnPlacementRegisterEvent.BUS.post(new SpawnPlacementRegisterEvent(forge));
        forge.forEach((type, merged) -> {
            if (!neoForge.containsKey(type) || changed(merged)) {
                replace(event, type, merged);
            }
        });
    }

    private static <T extends net.minecraft.world.entity.Entity>
            SpawnPlacementRegisterEvent.MergedSpawnPredicate<T> copy(
                    RegisterSpawnPlacementsEvent.MergedSpawnPredicate<T> merged) {
        return new SpawnPlacementRegisterEvent.MergedSpawnPredicate<>(
                merged.build(), merged.getSpawnType(), merged.getHeightmapType());
    }

    private static boolean changed(SpawnPlacementRegisterEvent.MergedSpawnPredicate<?> merged) {
        return !((List<?>) read(merged, "orPredicates")).isEmpty()
                || !((List<?>) read(merged, "andPredicates")).isEmpty()
                || read(merged, "replacementPredicate") != null;
    }

    @SuppressWarnings("unchecked")
    private static void replace(
            RegisterSpawnPlacementsEvent event,
            EntityType<?> type,
            SpawnPlacementRegisterEvent.MergedSpawnPredicate<?> merged) {
        event.register(
                (EntityType<Mob>) type,
                merged.getSpawnType(),
                merged.getHeightmapType(),
                (SpawnPlacements.SpawnPredicate<Mob>) merged.build(),
                RegisterSpawnPlacementsEvent.Operation.REPLACE);
    }

    private static Object read(Object owner, String name) {
        try {
            Field field = owner.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(owner);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(owner.getClass().getName() + "." + name + " cannot be read", e);
        }
    }
}
