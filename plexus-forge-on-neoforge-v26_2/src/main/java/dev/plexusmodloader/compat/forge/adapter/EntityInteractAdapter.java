package dev.plexusmodloader.compat.forge.adapter;

import net.minecraft.world.InteractionResult;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.bus.api.EventPriority;

/**
 * Forge's {@code PlayerInteractEvent.EntityInteractSpecific} from NeoForge's {@code EntityInteract} on 26.2 and 26.3,
 * where a player interacts with an entity in one step, at a point of it. On 26.1 NeoForge still has an event for each
 * step, which {@code EntityInteractAtAdapter} ({@code plexus-forge-on-neoforge-v26_1}) takes.
 */
public final class EntityInteractAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        host.game()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract.class,
                        EntityInteractAdapter::entityInteract);
    }

    private static void entityInteract(
            net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract event) {
        if (!PlayerInteractEvent.EntityInteractSpecific.BUS.hasListeners()) {
            return;
        }
        PlayerInteractEvent.EntityInteractSpecific forge = new PlayerInteractEvent.EntityInteractSpecific(
                event.getEntity(), event.getHand(), event.getTarget(), event.getLocation());
        if (PlayerInteractEvent.EntityInteractSpecific.BUS.post(forge)) {
            InteractionResult result = forge.getCancellationResult();
            event.setCancellationResult(result == null ? InteractionResult.PASS : result);
            event.setCanceled(true);
        }
    }
}
