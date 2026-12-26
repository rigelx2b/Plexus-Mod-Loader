package com.example.forgeonneoforgemissingmappings;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.MissingMappingsEvent;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge, ADR-0051 87: opened on a world saved with forge-on-neoforge-content but without that mod, this mod
 * renames the content mod's block and block item to its own through Forge's {@code MissingMappingsEvent}. It leaves the
 * content mod's sound event to the default warning, or fails it when the system property
 * {@value #FAIL_PROPERTY} is {@code true}, which must stop the world from loading. Once the server has started it logs
 * the block the content mod placed at 0 100 0.
 */
@Mod(ForgeOnNeoForgeMissingMappings.MOD_ID)
public final class ForgeOnNeoForgeMissingMappings {

    static final String MOD_ID = "forge_on_neoforge_missing_mappings";
    static final String FAIL_PROPERTY = "forge_on_neoforge_missing_mappings.fail";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static final String OLD_NAMESPACE = "forge_on_neoforge_content";
    private static final Identifier OLD_BLOCK = Identifier.fromNamespaceAndPath(OLD_NAMESPACE, "probe_block");
    private static final Identifier OLD_SOUND = Identifier.fromNamespaceAndPath(OLD_NAMESPACE, "probe_sound");

    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.Keys.ITEMS, MOD_ID);

    static final RegistryObject<Block> BLOCK = BLOCKS.register(
            "renamed_block",
            () -> new Block(BlockBehaviour.Properties.of().strength(1.0F).setId(BLOCKS.key("renamed_block"))));
    static final RegistryObject<Item> ITEM = ITEMS.register(
            "renamed_block",
            () -> new BlockItem(
                    BLOCK.get(),
                    new Item.Properties().setId(ITEMS.key("renamed_block")).useBlockDescriptionPrefix()));

    public ForgeOnNeoForgeMissingMappings(FMLJavaModLoadingContext context) {
        BusGroup modBus = context.getModBusGroup();
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        MissingMappingsEvent.BUS.addListener(ForgeOnNeoForgeMissingMappings::missingMappings);
        ServerStartedEvent.BUS.addListener(ForgeOnNeoForgeMissingMappings::serverStarted);
        LOGGER.info("[{}] constructed", MOD_ID);
    }

    private static void missingMappings(MissingMappingsEvent event) {
        if (event.getKey().equals(Registries.BLOCK)) {
            for (MissingMappingsEvent.Mapping<Block> mapping : event.getAllMappings(Registries.BLOCK)) {
                seen(mapping);
                if (mapping.getKey().equals(OLD_BLOCK)) {
                    mapping.remap(BLOCK.get());
                }
            }
        } else if (event.getKey().equals(Registries.ITEM)) {
            for (MissingMappingsEvent.Mapping<Item> mapping : event.getAllMappings(Registries.ITEM)) {
                seen(mapping);
                if (mapping.getKey().equals(OLD_BLOCK)) {
                    mapping.remap(ITEM.get());
                }
            }
        } else if (event.getKey().equals(Registries.SOUND_EVENT)) {
            for (MissingMappingsEvent.Mapping<?> mapping : event.getAllMappings(Registries.SOUND_EVENT)) {
                seen(mapping);
                if (mapping.getKey().equals(OLD_SOUND) && Boolean.getBoolean(FAIL_PROPERTY)) {
                    mapping.fail();
                }
            }
        }
    }

    private static void seen(MissingMappingsEvent.Mapping<?> mapping) {
        LOGGER.info(
                "[{}] missing mapping in {}: {} (id {})",
                MOD_ID,
                mapping.getRegistry().getRegistryKey().identifier(),
                mapping.getKey(),
                mapping.getId());
    }

    private static void serverStarted(ServerStartedEvent event) {
        Block block = event.getServer()
                .overworld()
                .getBlockState(new BlockPos(0, 100, 0))
                .getBlock();
        LOGGER.info("[{}] block at 0 100 0: {}", MOD_ID, BuiltInRegistries.BLOCK.getKey(block));
    }
}
