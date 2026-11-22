package com.example.forgeonneoforgeextensionoverride;

import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge, F-N5: a Forge mod whose item overrides a method Forge's {@code IForgeItem} adds to {@code Item},
 * {@code getEntityLifespan(ItemStack, Level)}, which NeoForge's {@code IItemExtension} has with the same name and
 * descriptor. The link check lets the mod run, and NeoForge's game calls the override when it makes an item entity.
 */
@Mod(ForgeOnNeoForgeExtensionOverride.MOD_ID)
public final class ForgeOnNeoForgeExtensionOverride {

    static final String MOD_ID = "forge_on_neoforge_extension_override";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    private static final int LIFESPAN = 1234;
    private static final AtomicInteger CALLS = new AtomicInteger();

    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, MOD_ID);

    static final RegistryObject<Item> ITEM = ITEMS.register(
            "lifespan_item", () -> new LifespanItem(new Item.Properties().setId(ITEMS.key("lifespan_item"))));

    public ForgeOnNeoForgeExtensionOverride(FMLJavaModLoadingContext context) {
        ITEMS.register(context.getModBusGroup());
        ServerStartedEvent.BUS.addListener(ForgeOnNeoForgeExtensionOverride::serverStarted);
        LOGGER.info("[{}] constructed", MOD_ID);
    }

    private static void serverStarted(ServerStartedEvent event) {
        ServerLevel level = event.getServer().overworld();
        new ItemEntity(level, 0.5, 100, 0.5, new ItemStack(ITEM.get()));
        LOGGER.info("[{}] getEntityLifespan called by the game: {}", MOD_ID, CALLS.get() > 0);
    }

    /** Overrides Forge's {@code IForgeItem.getEntityLifespan}, whose signature NeoForge's extension shares. */
    static final class LifespanItem extends Item {

        LifespanItem(Item.Properties properties) {
            super(properties);
        }

        public int getEntityLifespan(ItemStack stack, Level level) {
            CALLS.incrementAndGet();
            return LIFESPAN;
        }
    }
}
