package com.example.forgeonneoforgeextensionunfit;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge, F-N5: a Forge mod whose item overrides {@code onEntitySwing(ItemStack, LivingEntity)}, a method only
 * Forge's {@code IForgeItem} adds to {@code Item} (NeoForge's {@code IItemExtension} takes a third argument). NeoForge's
 * game would never call it, so the link check leaves the mod out before it runs.
 */
@Mod(ForgeOnNeoForgeExtensionUnfit.MOD_ID)
public final class ForgeOnNeoForgeExtensionUnfit {

    static final String MOD_ID = "forge_on_neoforge_extension_unfit";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, MOD_ID);

    static final RegistryObject<Item> ITEM =
            ITEMS.register("swing_item", () -> new SwingItem(new Item.Properties().setId(ITEMS.key("swing_item"))));

    public ForgeOnNeoForgeExtensionUnfit(FMLJavaModLoadingContext context) {
        ITEMS.register(context.getModBusGroup());
        LOGGER.info("[{}] constructed", MOD_ID);
    }

    /** Overrides Forge's {@code IForgeItem.onEntitySwing}, which NeoForge's game does not have. */
    static final class SwingItem extends Item {

        SwingItem(Item.Properties properties) {
            super(properties);
        }

        public boolean onEntitySwing(ItemStack stack, LivingEntity entity) {
            return true;
        }
    }
}
