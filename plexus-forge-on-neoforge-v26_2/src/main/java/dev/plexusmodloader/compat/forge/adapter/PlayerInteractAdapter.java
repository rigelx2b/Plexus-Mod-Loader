package dev.plexusmodloader.compat.forge.adapter;

import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.bus.api.EventPriority;

/**
 * Forge's {@code PlayerInteractEvent.LeftClickBlock} and {@code PlayerEvent.BreakSpeed} from NeoForge's, on every 26.x
 * release. {@code EntityInteractSpecific} is {@link EntityInteractAdapter}'s and {@code EntityInteractAtAdapter}'s.
 */
public final class PlayerInteractAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        host.game()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock.class,
                        PlayerInteractAdapter::leftClickBlock);
        host.game()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        net.neoforged.neoforge.event.entity.player.PlayerEvent.BreakSpeed.class,
                        PlayerInteractAdapter::breakSpeed);
    }

    private static void leftClickBlock(
            net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock event) {
        if (!PlayerInteractEvent.LeftClickBlock.BUS.hasListeners()) {
            return;
        }
        PlayerInteractEvent.LeftClickBlock forge = new PlayerInteractEvent.LeftClickBlock(
                event.getEntity(),
                event.getPos(),
                event.getFace(),
                PlayerInteractEvent.LeftClickBlock.Action.valueOf(
                        event.getAction().name()));
        forge.setUseBlock(Results.forge(event.getUseBlock()));
        forge.setUseItem(Results.forge(event.getUseItem()));
        boolean cancelled = PlayerInteractEvent.LeftClickBlock.BUS.post(forge);
        event.setUseBlock(Results.neoForge(forge.getUseBlock()));
        event.setUseItem(Results.neoForge(forge.getUseItem()));
        if (cancelled) {
            event.setCanceled(true);
        }
    }

    private static void breakSpeed(net.neoforged.neoforge.event.entity.player.PlayerEvent.BreakSpeed event) {
        if (!PlayerEvent.BreakSpeed.BUS.hasListeners()) {
            return;
        }
        PlayerEvent.BreakSpeed forge = new PlayerEvent.BreakSpeed(
                event.getEntity(),
                event.getState(),
                event.getOriginalSpeed(),
                event.getPosition().orElse(null));
        forge.setNewSpeed(event.getNewSpeed());
        if (PlayerEvent.BreakSpeed.BUS.post(forge)) {
            event.setCanceled(true);
        }
        event.setNewSpeed(forge.getNewSpeed());
    }
}
