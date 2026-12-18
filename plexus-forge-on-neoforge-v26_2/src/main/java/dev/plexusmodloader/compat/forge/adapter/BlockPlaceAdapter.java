package dev.plexusmodloader.compat.forge.adapter;

import net.minecraftforge.event.level.BlockEvent;
import net.neoforged.bus.api.EventPriority;

/**
 * Forge's {@code BlockEvent.EntityPlaceEvent} and {@code EntityMultiPlaceEvent} from NeoForge's. NeoForge's second event
 * is a subclass of the first and reaches its listeners too; Forge posts each to its own bus only, as here.
 */
public final class BlockPlaceAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        BlockSnapshots.prepare();
        host.game()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent.class,
                        BlockPlaceAdapter::placed);
    }

    private static void placed(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent event) {
        boolean cancelled;
        if (event instanceof net.neoforged.neoforge.event.level.BlockEvent.EntityMultiPlaceEvent multi) {
            cancelled = BlockEvent.EntityMultiPlaceEvent.BUS.hasListeners()
                    && BlockEvent.EntityMultiPlaceEvent.BUS.post(new BlockEvent.EntityMultiPlaceEvent(
                            multi.getReplacedBlockSnapshots().stream()
                                    .map(BlockSnapshots::forge)
                                    .toList(),
                            multi.getPlacedAgainst(),
                            multi.getEntity()));
        } else {
            cancelled = BlockEvent.EntityPlaceEvent.BUS.hasListeners()
                    && BlockEvent.EntityPlaceEvent.BUS.post(new BlockEvent.EntityPlaceEvent(
                            BlockSnapshots.forge(event.getBlockSnapshot()),
                            event.getPlacedAgainst(),
                            event.getEntity()));
        }
        if (cancelled) {
            event.setCanceled(true);
        }
    }
}
