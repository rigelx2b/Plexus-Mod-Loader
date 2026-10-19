package dev.voidmodloader.game.layer.v26_2;

import dev.voidmodloader.api.content.EntityDataKey;
import dev.voidmodloader.api.data.DataTree;
import dev.voidmodloader.api.resource.ResourceId;
import dev.voidmodloader.api.world.StoredData;
import dev.voidmodloader.game.layer.v26_2.content.Nbt;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Mod data attached to entities, kept beside the game's entity objects (weakly, so unloaded
 * entities are collected) and saved under {@code vml_entity_data} in the entity's own save data.
 */
final class EntityData {

    private static final String KEY = "vml_entity_data";
    private static final Map<Entity, Map<ResourceId, DataTree>> DATA = Collections.synchronizedMap(new WeakHashMap<>());

    private EntityData() {}

    private static List<EntityDataKey> keys() {
        return LayerState.context()
                .map(context -> context.declarations().entityData())
                .orElse(List.of());
    }

    private static EntityDataKey declared(ResourceId id) {
        return keys().stream().filter(key -> key.id().equals(id)).findFirst().orElse(null);
    }

    static StoredData of(Entity entity, EntityDataKey key) {
        if (declared(key.id()) == null) {
            throw new IllegalArgumentException("Entity data key " + key.id() + " is not declared");
        }
        if (entity.level().isClientSide()) {
            DataTree copy = SyncChannel.playerData(key.id()).orElseGet(DataTree::create);
            return new StoredData() {
                @Override
                public DataTree data() {
                    return copy;
                }

                @Override
                public void markChanged() {
                    throw new IllegalStateException("Entity data is changed on the server");
                }
            };
        }
        DataTree tree;
        synchronized (DATA) {
            tree = DATA.computeIfAbsent(entity, ignored -> new LinkedHashMap<>())
                    .computeIfAbsent(key.id(), ignored -> DataTree.create());
        }
        return new StoredData() {
            @Override
            public DataTree data() {
                return tree;
            }

            @Override
            public void markChanged() {
                if (key.syncToOwner() && entity instanceof ServerPlayer player) {
                    SyncChannel.sendPlayerData(player, key.id(), tree);
                }
            }
        };
    }

    /** Before the return of {@code Entity.saveWithoutId}. */
    static void save(Entity entity, ValueOutput output) {
        Map<ResourceId, DataTree> data;
        synchronized (DATA) {
            Map<ResourceId, DataTree> stored = DATA.get(entity);
            data = stored == null ? Map.of() : new HashMap<>(stored);
        }
        if (data.isEmpty()) {
            return;
        }
        CompoundTag tag = new CompoundTag();
        data.forEach((id, tree) -> tag.put(id.toString(), Nbt.toTag(tree)));
        output.store(KEY, CompoundTag.CODEC, tag);
    }

    /** Before the return of {@code Entity.load}. */
    static void load(Entity entity, ValueInput input) {
        input.read(KEY, CompoundTag.CODEC).ifPresent(tag -> {
            Map<ResourceId, DataTree> data = new LinkedHashMap<>();
            for (String id : tag.keySet()) {
                Tag value = tag.get(id);
                int colon = id.indexOf(':');
                if (value instanceof CompoundTag compound && colon > 0) {
                    data.put(ResourceId.of(id.substring(0, colon), id.substring(colon + 1)), Nbt.fromTag(compound));
                }
            }
            DATA.put(entity, data);
        });
    }

    /** A respawned player keeps its data. */
    static void copy(Entity from, Entity to) {
        synchronized (DATA) {
            Map<ResourceId, DataTree> stored = DATA.get(from);
            if (stored != null) {
                Map<ResourceId, DataTree> copied = new LinkedHashMap<>();
                stored.forEach((id, tree) -> copied.put(id, tree.copy()));
                DATA.put(to, copied);
            }
        }
    }

    /** Sends a joining player all of its synchronised data. */
    static void sendAll(ServerPlayer player) {
        for (EntityDataKey key : keys()) {
            if (key.syncToOwner()) {
                of(player, key).markChanged();
            }
        }
    }
}
