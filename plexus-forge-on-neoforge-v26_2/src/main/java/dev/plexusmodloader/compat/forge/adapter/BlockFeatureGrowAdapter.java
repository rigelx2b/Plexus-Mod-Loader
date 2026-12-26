package dev.plexusmodloader.compat.forge.adapter;

import net.minecraftforge.common.util.Result;
import net.minecraftforge.event.level.BlockFeatureGrowEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.level.BlockGrowFeatureEvent;

/**
 * Forge's {@code BlockFeatureGrowEvent} from NeoForge's {@code BlockGrowFeatureEvent} (ADR-0051 169): a sapling, a fungus
 * or a mushroom about to grow. The feature Forge's listeners set is carried back, and {@code DENY} cancels NeoForge's
 * event; both keep the feature from growing.
 *
 * <p>Thread: the server thread.
 */
public final class BlockFeatureGrowAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        host.game()
                .addListener(EventPriority.NORMAL, false, BlockGrowFeatureEvent.class, BlockFeatureGrowAdapter::grow);
    }

    private static void grow(BlockGrowFeatureEvent event) {
        if (!BlockFeatureGrowEvent.BUS.hasListeners()) {
            return;
        }
        BlockFeatureGrowEvent forge =
                new BlockFeatureGrowEvent(event.getLevel(), event.getRandom(), event.getPos(), event.getFeature());
        BlockFeatureGrowEvent.BUS.post(forge);
        if (forge.getResult() == Result.DENY) {
            event.setCanceled(true);
        } else if (forge.getFeature() != event.getFeature()) {
            event.setFeature(forge.getFeature());
        }
    }
}
