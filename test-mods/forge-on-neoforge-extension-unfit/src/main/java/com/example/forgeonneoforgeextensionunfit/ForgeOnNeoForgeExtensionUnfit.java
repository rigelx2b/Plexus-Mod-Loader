package com.example.forgeonneoforgeextensionunfit;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge, F-N5: a Forge mod whose item overrides {@code getBurnTime(ItemStack, RecipeType)}, a method only
 * Forge's {@code IForgeItem} adds to {@code Item} (NeoForge's {@code IItemExtension} takes a third argument). NeoForge's
 * game would never call it, so the link check leaves the mod out before it runs.
 */
@Mod(ForgeOnNeoForgeExtensionUnfit.MOD_ID)
public final class ForgeOnNeoForgeExtensionUnfit {

    static final String MOD_ID = "forge_on_neoforge_extension_unfit";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, MOD_ID);

    static final RegistryObject<Item> ITEM =
            ITEMS.register("fuel_item", () -> new FuelItem(new Item.Properties().setId(ITEMS.key("fuel_item"))));

    public ForgeOnNeoForgeExtensionUnfit(FMLJavaModLoadingContext context) {
        ITEMS.register(context.getModBusGroup());
        LOGGER.info("[{}] constructed", MOD_ID);
    }

    /** Overrides Forge's {@code IForgeItem.getBurnTime}, which NeoForge's game does not have. */
    static final class FuelItem extends Item {

        FuelItem(Item.Properties properties) {
            super(properties);
        }

        public int getBurnTime(ItemStack stack, RecipeType<?> recipeType) {
            return 200;
        }
    }
}
