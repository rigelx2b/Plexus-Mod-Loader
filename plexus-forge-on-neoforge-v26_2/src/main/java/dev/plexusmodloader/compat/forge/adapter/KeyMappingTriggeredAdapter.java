package dev.plexusmodloader.compat.forge.adapter;

import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.InputEvent;

/**
 * Forge's {@code InputEvent.InteractionKeyMappingTriggered} from NeoForge's of the same name (ADR-0051 169), one class
 * with the mouse button that names the kind, as Forge has it up to 26.2. Cancelling and the hand swing are carried back.
 *
 * <p>Thread: the client thread.
 */
public final class KeyMappingTriggeredAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        host.game()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        InputEvent.InteractionKeyMappingTriggered.class,
                        KeyMappingTriggeredAdapter::triggered);
    }

    private static void triggered(InputEvent.InteractionKeyMappingTriggered event) {
        if (!net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered.BUS.hasListeners()) {
            return;
        }
        int button = event.isAttack() ? 0 : event.isUseItem() ? 1 : 2;
        net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered forge =
                new net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered(
                        button, event.getKeyMapping(), event.getHand());
        forge.setSwingHand(event.shouldSwingHand());
        if (net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered.BUS.post(forge)) {
            event.setCanceled(true);
        }
        event.setSwingHand(forge.shouldSwingHand());
    }
}
