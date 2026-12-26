package dev.plexusmodloader.compat.forge.adapter;

import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.bus.api.EventPriority;

/**
 * Forge's {@code RegisterColorHandlersEvent.Block} from NeoForge's {@code BlockTintSources}: both are posted when the
 * game's {@code BlockColors} has its own colors, and register with it.
 */
public final class BlockColorsAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        host.mod()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.BlockTintSources.class,
                        event -> RegisterColorHandlersEvent.Block.BUS.post(
                                new RegisterColorHandlersEvent.Block(event.getBlockColors())));
    }
}
