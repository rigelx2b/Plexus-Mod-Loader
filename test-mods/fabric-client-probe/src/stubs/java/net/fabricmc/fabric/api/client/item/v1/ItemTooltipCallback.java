package net.fabricmc.fabric.api.client.item.v1;

import java.util.List;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/** Compile-time stand-in for Fabric API's {@code ItemTooltipCallback}; never packaged. */
@FunctionalInterface
public interface ItemTooltipCallback {

    Event<ItemTooltipCallback> EVENT = null;

    void getTooltip(
            ItemStack stack, Item.TooltipContext tooltipContext, TooltipFlag tooltipFlag, List<Component> lines);
}
