package dev.plexusmodloader.compat.forge.adapter;

import com.mojang.datafixers.util.Either;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.minecart.MinecartSpawner;
import net.minecraft.world.level.BaseSpawner;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;

/**
 * Forge's {@code MobSpawnEvent.FinalizeSpawn} from NeoForge's {@code FinalizeSpawnEvent}, with what listeners set written
 * back. NeoForge names the block entity or entity that owns the spawner; Forge names the {@code BaseSpawner}, which the
 * mob spawner block and the minecart have (a trial spawner has none, so Forge's is {@code null}). NeoForge does not pass
 * the data of the spawner's entity, so {@code getSpawnTag()} is {@code null}, as for spawns without a spawner.
 */
public final class MobSpawnAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        host.game().addListener(EventPriority.NORMAL, false, FinalizeSpawnEvent.class, MobSpawnAdapter::finalizeSpawn);
    }

    private static void finalizeSpawn(FinalizeSpawnEvent event) {
        if (!MobSpawnEvent.FinalizeSpawn.BUS.hasListeners()) {
            return;
        }
        MobSpawnEvent.FinalizeSpawn forge = new MobSpawnEvent.FinalizeSpawn(
                event.getEntity(),
                event.getLevel(),
                event.getX(),
                event.getY(),
                event.getZ(),
                event.getDifficulty(),
                event.getSpawnType(),
                event.getSpawnData(),
                null,
                spawner(event.getSpawner()));
        if (MobSpawnEvent.FinalizeSpawn.BUS.post(forge)) {
            event.setCanceled(true);
        }
        if (forge.getDifficulty() != event.getDifficulty()) {
            event.setDifficulty(forge.getDifficulty());
        }
        if (forge.getSpawnData() != event.getSpawnData()) {
            event.setSpawnData(forge.getSpawnData());
        }
        if (forge.isSpawnCancelled() && !event.isSpawnCancelled()) {
            event.setSpawnCancelled(true);
        }
    }

    private static BaseSpawner spawner(Either<BlockEntity, Entity> owner) {
        if (owner == null) {
            return null;
        }
        return owner.map(
                block -> block instanceof SpawnerBlockEntity spawner ? spawner.getSpawner() : null,
                entity -> entity instanceof MinecartSpawner spawner ? spawner.getSpawner() : null);
    }
}
