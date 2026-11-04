package dev.plexusmodloader.game.layer.v1_20_1;

import dev.plexusmodloader.api.event.world.WorldEvents;
import dev.plexusmodloader.api.world.WorldView;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.util.ProgressListener;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Lifecycle hooks for Minecraft 1.20.1 server, worlds, and players.
 */
public final class LifecycleHooks {

    private static final Logger LOGGER = LoggerFactory.getLogger("Plexus Mod Loader");

    private LifecycleHooks() {}

    /** Before the return of {@code MinecraftServer.createLevels(ChunkProgressListener)}. */
    public static void onLevelsCreated(
            MinecraftServer server, net.minecraft.server.level.progress.ChunkProgressListener listener) {
        LayerState.context().ifPresent(context -> {
            for (ServerLevel level : server.getAllLevels()) {
                WorldView view = Views.world(level);
                context.events().publish(WorldEvents.LOADED, l -> l.onWorld(view));
            }
        });
    }

    /** Head of {@code ServerLevel.save(ProgressListener, boolean, boolean)}. */
    public static void onLevelSave(ServerLevel level, ProgressListener progress, boolean flush, boolean skipSave) {}

    /** Before each return of {@code MinecraftServer.tickServer(BooleanSupplier)}. */
    public static void onServerTickEnd(MinecraftServer server, java.util.function.BooleanSupplier hasTimeLeft) {}

    /** Runs right before each {@code ServerLevel.close()} call in {@code MinecraftServer.stopServer()}. */
    public static void onCloseLevel(ServerLevel level) {}

    /** Before the return of {@code MinecraftServer.stopServer()}. */
    public static void onServerStopped(MinecraftServer server) {
        LOGGER.info("[Plexus Mod Loader] Server stopped after saving and closing its worlds");
    }

    /** Before the return of {@code PlayerList.respawn} in Minecraft 1.20.1. */
    public static ServerPlayer onPlayerRespawned(
            PlayerList players, ServerPlayer oldPlayer, boolean returnedFromEnd, ServerPlayer newPlayer) {
        return newPlayer;
    }

    /** Runs right after {@code ServerChunkCache.addEntity} in {@code ServerLevel.EntityCallbacks.onTrackingStart}. */
    public static void onEntityTracked(ServerChunkCache chunks, Entity entity) {}
}
