package dev.plexusmodloader.compat.forge.adapter;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.util.Result;
import net.minecraftforge.event.level.BlockEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;

/**
 * Forge's {@code BlockEvent.BreakEvent} from NeoForge's {@code BreakBlockEvent}. Forge posts it on the server only and
 * reads the answer from its result ({@code DENY} keeps the block, and is what it starts with when the game already
 * refused); cancelling alone changes nothing there. The experience a listener sets is dropped in place of NeoForge's in
 * the {@code BlockDropsEvent} of the same block, which follows on the same thread.
 */
public final class BlockBreakAdapter implements ForgeAdapter {

    /** The experience a Forge listener set for the block being broken; server thread. */
    private static Changed changed;

    private record Changed(Level level, BlockPos pos, int experience) {}

    @Override
    public void install(AdapterHost host) {
        host.game().addListener(EventPriority.NORMAL, true, BreakBlockEvent.class, BlockBreakAdapter::broken);
        host.game().addListener(EventPriority.NORMAL, false, BlockDropsEvent.class, BlockBreakAdapter::dropped);
    }

    /**
     * In place of {@code BlockState.getExpDrop(LevelReader, RandomSource, BlockPos, int, int)}, a member of
     * MinecraftForge's patched game that the constructor of Forge's event calls: NeoForge's experience of the block
     * without its tool, which {@link #broken} replaces.
     */
    public static int experience(
            BlockState state, LevelReader level, RandomSource random, BlockPos pos, int fortune, int silkTouch) {
        return level instanceof LevelAccessor accessor
                ? state.getExpDrop(accessor, pos, level.getBlockEntity(pos), null, ItemStack.EMPTY)
                : 0;
    }

    private static void broken(BreakBlockEvent event) {
        changed = null;
        if (!(event.getPlayer() instanceof ServerPlayer player)
                || !(event.getLevel() instanceof Level level)
                || !BlockEvent.BreakEvent.BUS.hasListeners()) {
            return;
        }
        BlockPos pos = event.getPos();
        BlockState state = event.getState();
        BlockEvent.BreakEvent forge =
                new BlockEvent.BreakEvent(level, pos, state, player, event.isCanceled() ? Result.DENY : Result.DEFAULT);
        int experience = forge.getExpToDrop() == 0
                ? 0
                : state.getExpDrop(level, pos, level.getBlockEntity(pos), player, player.getMainHandItem());
        forge.setExpToDrop(experience);
        boolean denied = BlockEvent.BreakEvent.BUS.fire(forge).getResult().isDenied();
        if (denied != event.isCanceled()) {
            event.setCanceled(denied);
        }
        if (denied) {
            BlockEntity blockEntity = level.getBlockEntity(pos);
            Packet<?> update = blockEntity == null ? null : blockEntity.getUpdatePacket();
            if (update != null) {
                player.connection.send(update);
            }
        } else if (forge.getExpToDrop() != experience) {
            changed = new Changed(level, pos.immutable(), forge.getExpToDrop());
        }
    }

    private static void dropped(BlockDropsEvent event) {
        Changed set = changed;
        if (set != null && set.level() == event.getLevel() && set.pos().equals(event.getPos())) {
            changed = null;
            event.setDroppedExperience(Math.max(0, set.experience()));
        }
    }
}
