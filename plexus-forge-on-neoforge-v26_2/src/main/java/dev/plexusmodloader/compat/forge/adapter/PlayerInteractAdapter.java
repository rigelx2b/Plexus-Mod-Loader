package dev.plexusmodloader.compat.forge.adapter;

import net.minecraft.world.InteractionResult;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.bus.api.EventPriority;

/**
 * Forge's {@code PlayerInteractEvent.LeftClickBlock} and {@code EntityInteractSpecific} and {@code
 * PlayerEvent.BreakSpeed} from NeoForge's. In Minecraft 26.2 and 26.3 a player interacts with an entity in one step, at a
 * point of it; Forge names that event {@code EntityInteractSpecific} and NeoForge {@code EntityInteract}.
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
                        net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract.class,
                        PlayerInteractAdapter::entityInteract);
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
