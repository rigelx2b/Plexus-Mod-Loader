package dev.plexusmodloader.compat.forge.adapter;

import net.minecraft.util.TriState;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.util.Result;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;

/**
 * Forge's {@code EntityItemPickupEvent} from NeoForge's {@code ItemEntityPickupEvent.Pre}. Cancelling leaves the item on
 * the ground in both. Forge's {@code ALLOW} says that the listener took the items itself: the game adds nothing to the
 * inventory and removes the item entity when its stack is empty. NeoForge's {@code TRUE} means something else (pick up
 * despite the delay), so that is done here and NeoForge's own pickup is stopped.
 */
public final class ItemPickupAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        host.game()
                .addListener(
                        EventPriority.NORMAL, false, ItemEntityPickupEvent.Pre.class, ItemPickupAdapter::beforePickup);
    }

    private static void beforePickup(ItemEntityPickupEvent.Pre event) {
        if (!EntityItemPickupEvent.BUS.hasListeners() || event.canPickup().isFalse()) {
            return;
        }
        Player player = event.getPlayer();
        ItemEntity item = event.getItemEntity();
        int count = item.getItem().getCount();
        EntityItemPickupEvent forge = new EntityItemPickupEvent(player, item);
        if (EntityItemPickupEvent.BUS.post(forge)) {
            event.setCanPickup(TriState.FALSE);
        } else if (forge.getResult() == Result.ALLOW) {
            event.setCanPickup(TriState.FALSE);
            if (item.getItem().isEmpty()) {
                player.take(item, count);
                item.discard();
            }
        }
    }
}
