package dev.plexusmodloader.compat.forge.adapter;

import net.minecraftforge.common.ToolAction;
import net.minecraftforge.event.level.BlockEvent;
import net.neoforged.bus.api.EventPriority;

/**
 * Forge's {@code BlockEvent.BlockToolModificationEvent} from NeoForge's, with the state a listener set written back.
 * Forge's {@code ToolAction} and NeoForge's {@code ItemAbility} are the same names behind two types.
 */
public final class ToolModificationAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        host.game()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        net.neoforged.neoforge.event.level.BlockEvent.BlockToolModificationEvent.class,
                        ToolModificationAdapter::modified);
    }

    private static void modified(net.neoforged.neoforge.event.level.BlockEvent.BlockToolModificationEvent event) {
        if (!BlockEvent.BlockToolModificationEvent.BUS.hasListeners()) {
            return;
        }
        BlockEvent.BlockToolModificationEvent forge = new BlockEvent.BlockToolModificationEvent(
                event.getState(),
                event.getContext(),
                ToolAction.get(event.getItemAbility().name()),
                event.isSimulated());
        forge.setFinalState(event.getFinalState());
        if (BlockEvent.BlockToolModificationEvent.BUS.post(forge)) {
            event.setCanceled(true);
        }
        if (forge.getFinalState() != event.getFinalState()) {
            event.setFinalState(forge.getFinalState());
        }
    }
}
