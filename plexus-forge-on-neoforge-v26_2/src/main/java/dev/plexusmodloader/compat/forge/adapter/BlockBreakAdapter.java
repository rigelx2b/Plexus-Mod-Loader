package dev.plexusmodloader.compat.forge.adapter;

import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;

/**
 * Forge's {@code BlockEvent.BreakEvent} from NeoForge's {@code BreakBlockEvent}, which 26.1.2 and later have ({@link
 * BlockBreaks}). {@code BlockEventBreakAdapter} is for 26.1 and 26.1.1.
 */
public final class BlockBreakAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        host.game().addListener(EventPriority.NORMAL, true, BreakBlockEvent.class, BlockBreakAdapter::broken);
        BlockBreaks.install(host);
    }

    private static void broken(BreakBlockEvent event) {
        boolean denied = BlockBreaks.denied(
                event.getPlayer(), event.getLevel(), event.getPos(), event.getState(), event.isCanceled());
        if (denied != event.isCanceled()) {
            event.setCanceled(denied);
        }
    }
}
