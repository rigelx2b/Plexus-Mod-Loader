package net.fabricmc.fabric.api.item.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.core.Holder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

/** Compile-time stand-in for Fabric API's {@code EnchantmentEvents}; never packaged. */
public final class EnchantmentEvents {
    public static final Event<AllowEnchanting> ALLOW_ENCHANTING = null;

    private EnchantmentEvents() {}

    public interface AllowEnchanting {
        TriState allowEnchanting(
                Holder<Enchantment> enchantment, ItemStack target, EnchantingContext enchantingContext);
    }
}
