package dev.plexusmodloader.compat.forge.adapter;

import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * Forge's {@code BlockEvent.BreakEvent} from NeoForge's event of the same name ({@link BlockBreaks}) on 26.1 and 26.1.1
 * (ADR-0051 160). NeoForge 26.1.2 has {@code BreakBlockEvent} instead, for {@link BlockBreakAdapter}.
 */
public final class BlockEventBreakAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        host.game()
                .addListener(EventPriority.NORMAL, true, BlockEvent.BreakEvent.class, BlockEventBreakAdapter::broken);
        BlockBreaks.install(host);
    }

    private static void broken(BlockEvent.BreakEvent event) {
        boolean denied = BlockBreaks.denied(
                event.getPlayer(), event.getLevel(), event.getPos(), event.getState(), event.isCanceled());
        if (denied != event.isCanceled()) {
            event.setCanceled(denied);
        }
    }
}
