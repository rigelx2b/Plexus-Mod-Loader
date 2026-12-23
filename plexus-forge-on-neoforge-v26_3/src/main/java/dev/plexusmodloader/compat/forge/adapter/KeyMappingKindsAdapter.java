package dev.plexusmodloader.compat.forge.adapter;

import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.InputEvent;

/**
 * Forge's {@code InputEvent.InteractionKeyMappingTriggered} from NeoForge's of the same name (ADR-0051 169), one class
 * for each kind, as Forge has it on 26.3. Cancelling and the hand swing are carried back.
 *
 * <p>Thread: the client thread.
 */
public final class KeyMappingKindsAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        host.game()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        InputEvent.InteractionKeyMappingTriggered.class,
                        KeyMappingKindsAdapter::triggered);
    }

    private static void triggered(InputEvent.InteractionKeyMappingTriggered event) {
        if (event.isAttack()) {
            net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered.Attack forge =
                    new net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered.Attack(
                            event.getKeyMapping(), event.getHand());
            forge.setSwingHand(event.shouldSwingHand());
            if (net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered.Attack.BUS.post(forge)) {
                event.setCanceled(true);
            }
            event.setSwingHand(forge.shouldSwingHand());
        } else if (event.isUseItem()) {
            net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered.UseItem forge =
                    new net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered.UseItem(
                            event.getKeyMapping(), event.getHand());
            forge.setSwingHand(event.shouldSwingHand());
            if (net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered.UseItem.BUS.post(forge)) {
                event.setCanceled(true);
            }
            event.setSwingHand(forge.shouldSwingHand());
        } else if (event.isPickBlock()) {
            net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered.PickBlock forge =
                    new net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered.PickBlock(
                            event.getKeyMapping(), event.getHand());
            forge.setSwingHand(event.shouldSwingHand());
            if (net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered.PickBlock.BUS.post(forge)) {
                event.setCanceled(true);
            }
            event.setSwingHand(forge.shouldSwingHand());
        }
    }
}
