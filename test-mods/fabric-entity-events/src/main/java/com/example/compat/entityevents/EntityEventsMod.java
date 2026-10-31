package com.example.compat.entityevents;

import java.lang.reflect.InvocationTargetException;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.util.EventResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Fabric API's sleep events: once the server has started, a fake player uses a bed at midnight with a zombie next to
 * it. The bed, the time and the zombie come from commands, which read the same on 26.2 and 26.3. Each listener prints
 * one log line; the monsters listener lets the player sleep next to the zombie. The bed is used a few ticks later,
 * once the game has taken the new time into its sleeping rule. Fabric API's {@code FakePlayer} does not
 * start sleeping, so the run ends after the checks.
 */
public final class EntityEventsMod implements ModInitializer {

    private static final String PREFIX = "[fabric_entity_events] ";

    private static BlockPos bed;
    private static int ticksToBed = -1;

    @Override
    public void onInitialize() {
        EntitySleepEvents.ALLOW_SLEEPING.register((player, pos) -> {
            if (pos.equals(bed)) {
                System.out.println(PREFIX + "ALLOW_SLEEPING at the bed");
            }
            return null;
        });
        EntitySleepEvents.MODIFY_SLEEPING_DIRECTION.register((entity, pos, direction) -> {
            if (pos.equals(bed)) {
                System.out.println(PREFIX + "MODIFY_SLEEPING_DIRECTION at the bed: " + direction);
            }
            return direction;
        });
        EntitySleepEvents.ALLOW_SETTING_SPAWN.register((player, pos) -> {
            if (pos.equals(bed)) {
                System.out.println(PREFIX + "ALLOW_SETTING_SPAWN at the bed");
            }
            return true;
        });
        EntitySleepEvents.ALLOW_NEARBY_MONSTERS.register((player, pos, vanillaResult) -> {
            if (pos.equals(bed)) {
                System.out.println(PREFIX + "ALLOW_NEARBY_MONSTERS at the bed, vanilla result: " + vanillaResult);
            }
            return EventResult.ALLOW;
        });
        ServerLifecycleEvents.SERVER_STARTED.register(EntityEventsMod::onServerStarted);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (ticksToBed > 0 && --ticksToBed == 0) {
                useBed(server.overworld());
            }
        });
    }

    private static void onServerStarted(MinecraftServer server) {
        ServerLevel level = server.overworld();
        level.getChunk(0, 0);
        bed = new BlockPos(4, level.getMinY() + 200, 4);
        String head = bed.getX() + " " + bed.getY() + " " + bed.getZ();
        String foot = bed.getX() + " " + bed.getY() + " " + (bed.getZ() + 1);
        // The game test server runs on peaceful, where the zombie would be removed at once.
        command(server, "difficulty easy");
        command(server, "time set midnight");
        // Keeps the chunk, and the zombie in it, loaded until the bed is used.
        command(server, "forceload add " + bed.getX() + " " + bed.getZ());
        command(server, "setblock " + head + " minecraft:red_bed[facing=north,part=head]");
        command(server, "setblock " + foot + " minecraft:red_bed[facing=north,part=foot]");
        command(
                server,
                "summon minecraft:zombie " + bed.getX() + " " + bed.getY() + " " + (bed.getZ() + 3)
                        + " {NoAI:1b,PersistenceRequired:1b}");
        ticksToBed = 5;
    }

    private static void useBed(ServerLevel level) {
        ServerPlayer player = fakePlayer(level);
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(bed.getX() + 0.5, bed.getY(), bed.getZ() + 1.5);
        level.getBlockState(bed)
                .useWithoutItem(level, player, new BlockHitResult(Vec3.atCenterOf(bed), Direction.UP, bed, false));
    }

    private static void command(MinecraftServer server, String command) {
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
    }

    /** Fabric API's {@code FakePlayer.get(ServerLevel)}, through reflection: no stub of a game class subclass. */
    private static ServerPlayer fakePlayer(ServerLevel level) {
        try {
            return (ServerPlayer) Class.forName("net.fabricmc.fabric.api.entity.FakePlayer")
                    .getMethod("get", ServerLevel.class)
                    .invoke(null, level);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException("FakePlayer.get failed", e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Fabric API has no FakePlayer.get(ServerLevel)", e);
        }
    }
}
