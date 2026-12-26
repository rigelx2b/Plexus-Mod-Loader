package net.fabricmc.fabric.api.entity.event.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.util.EventResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** Compile-time stand-in for Fabric API's {@code EntitySleepEvents}; never packaged. */
public final class EntitySleepEvents {

    public static final Event<AllowSleeping> ALLOW_SLEEPING = null;
    public static final Event<ModifySleepingDirection> MODIFY_SLEEPING_DIRECTION = null;
    public static final Event<AllowSettingSpawn> ALLOW_SETTING_SPAWN = null;
    public static final Event<AllowNearbyMonsters> ALLOW_NEARBY_MONSTERS = null;

    private EntitySleepEvents() {}

    @FunctionalInterface
    public interface AllowSleeping {
        Player.BedSleepingProblem allowSleep(Player player, BlockPos sleepingPos);
    }

    @FunctionalInterface
    public interface ModifySleepingDirection {
        Direction modifySleepDirection(LivingEntity entity, BlockPos sleepingPos, Direction sleepingDirection);
    }

    @FunctionalInterface
    public interface AllowSettingSpawn {
        boolean allowSettingSpawn(Player player, BlockPos sleepingPos);
    }

    @FunctionalInterface
    public interface AllowNearbyMonsters {
        EventResult allowNearbyMonsters(Player player, BlockPos sleepingPos, boolean vanillaResult);
    }
}
