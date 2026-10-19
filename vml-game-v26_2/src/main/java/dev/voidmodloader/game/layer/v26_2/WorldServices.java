package dev.voidmodloader.game.layer.v26_2;

import dev.voidmodloader.api.data.DataTree;
import dev.voidmodloader.api.event.world.WorldEvents;
import dev.voidmodloader.api.resource.ResourceId;
import dev.voidmodloader.api.world.StoredData;
import dev.voidmodloader.game.layer.v26_2.content.Nbt;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** World storage ({@link StoredData}) and per-dimension task scheduling. */
final class WorldServices {

    private static final Logger LOGGER = LoggerFactory.getLogger("VML");
    private static final Map<ResourceId, SavedDataType<ModSavedData>> TYPES = new ConcurrentHashMap<>();
    private static final Map<ServerLevel, LevelTasks> TASKS = new WeakHashMap<>();

    private WorldServices() {}

    static StoredData storage(ServerLevel level, ResourceId id) {
        SavedDataType<ModSavedData> type = TYPES.computeIfAbsent(
                id,
                key -> new SavedDataType<>(
                        Views.id(key),
                        ModSavedData::new,
                        CompoundTag.CODEC.xmap(
                                tag -> new ModSavedData(Nbt.fromTag(tag)), saved -> Nbt.toTag(saved.tree)),
                        // Only applied to data saved by older game versions; VML data is always current.
                        DataFixTypes.SAVED_DATA_COMMAND_STORAGE));
        ModSavedData saved = level.getDataStorage().computeIfAbsent(type);
        return new StoredData() {
            @Override
            public DataTree data() {
                return saved.tree;
            }

            @Override
            public void markChanged() {
                saved.setDirty();
            }
        };
    }

    static void schedule(ServerLevel level, int ticks, Runnable task) {
        if (ticks < 0) {
            throw new IllegalArgumentException("ticks must be >= 0: " + ticks);
        }
        synchronized (TASKS) {
            LevelTasks tasks = TASKS.computeIfAbsent(level, ignored -> new LevelTasks());
            tasks.queue.add(new Task(tasks.ticks + ticks + 1, tasks.sequence++, task));
        }
    }

    /** Called at the start of every tick of {@code level}. */
    static void tick(ServerLevel level) {
        LevelTasks tasks;
        boolean first;
        synchronized (TASKS) {
            first = !TASKS.containsKey(level);
            tasks = TASKS.computeIfAbsent(level, ignored -> new LevelTasks());
        }
        if (first) {
            LayerState.context()
                    .ifPresent(context -> context.events()
                            .publish(WorldEvents.READY, listener -> listener.onWorldReady(Views.world(level))));
        }
        tasks.ticks++;
        while (!tasks.queue.isEmpty() && tasks.queue.peek().dueTick() <= tasks.ticks) {
            Task task = tasks.queue.poll();
            try {
                task.action().run();
            } catch (RuntimeException e) {
                LOGGER.error(
                        "[VML] VML-SCHEDULE-001 a scheduled task failed in {}",
                        level.dimension().identifier(),
                        e);
            }
        }
    }

    private static final class LevelTasks {
        long ticks;
        long sequence;
        final PriorityQueue<Task> queue = new PriorityQueue<>((a, b) -> a.dueTick() != b.dueTick()
                ? Long.compare(a.dueTick(), b.dueTick())
                : Long.compare(a.sequence(), b.sequence()));
    }

    private record Task(long dueTick, long sequence, Runnable action) {}

    static final class ModSavedData extends SavedData {

        final DataTree tree;

        ModSavedData() {
            this(DataTree.create());
        }

        ModSavedData(DataTree tree) {
            this.tree = tree;
        }
    }
}
