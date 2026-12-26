package dev.plexusmodloader.compat.forge.adapter;

import net.minecraft.world.InteractionResult;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.bus.api.EventPriority;

/**
 * Forge's {@code PlayerInteractEvent.EntityInteractSpecific} from NeoForge's event of the same name on 26.1, 26.1.1 and
 * 26.1.2 (ADR-0051 160). NeoForge posts it on both sides with the point relative to the entity, before {@code
 * Player.interactOn}, and returns the listener's result when it is cancelled ({@code javap}, NeoForge {@code
 * 26.1.0.19-beta}). Its {@code EntityInteract}, posted inside {@code interactOn}, has no point and no Forge event. From
 * 26.2 NeoForge has only that one, with the point, for {@link EntityInteractAdapter}.
 */
public final class EntityInteractAtAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        host.game()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteractSpecific.class,
                        EntityInteractAtAdapter::entityInteract);
    }

    private static void entityInteract(
            net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteractSpecific event) {
        if (!PlayerInteractEvent.EntityInteractSpecific.BUS.hasListeners()) {
            return;
        }
        PlayerInteractEvent.EntityInteractSpecific forge = new PlayerInteractEvent.EntityInteractSpecific(
                event.getEntity(), event.getHand(), event.getTarget(), event.getLocalPos());
        if (PlayerInteractEvent.EntityInteractSpecific.BUS.post(forge)) {
            InteractionResult result = forge.getCancellationResult();
            event.setCancellationResult(result == null ? InteractionResult.PASS : result);
            event.setCanceled(true);
        }
    }
}
