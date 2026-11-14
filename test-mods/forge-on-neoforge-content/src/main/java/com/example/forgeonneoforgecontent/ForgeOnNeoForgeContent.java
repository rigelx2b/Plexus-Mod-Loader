package com.example.forgeonneoforgecontent;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge, F-N4: a Forge mod that registers a block and its block item with Forge's {@code DeferredRegister},
 * one with a vanilla registry key and one with a key of {@code ForgeRegistries.Keys}, and checks them in the game once
 * the server has started. The item's supplier reads the block's {@code RegistryObject}, so blocks must be registered
 * before items, as on Forge. A sound event covers a registry without intrusive holders.
 */
@Mod(ForgeOnNeoForgeContent.MOD_ID)
public final class ForgeOnNeoForgeContent {

    static final String MOD_ID = "forge_on_neoforge_content";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.Keys.ITEMS, MOD_ID);

    static final RegistryObject<Block> BLOCK = BLOCKS.register(
            "probe_block",
            () -> new Block(BlockBehaviour.Properties.of().strength(1.0F).setId(BLOCKS.key("probe_block"))));
    static final RegistryObject<Item> ITEM = ITEMS.register(
            "probe_block",
            () -> new BlockItem(
                    BLOCK.get(),
                    new Item.Properties().setId(ITEMS.key("probe_block")).useBlockDescriptionPrefix()));

    /** Sound events are a registry without intrusive holders, unlike blocks and items. */
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, MOD_ID);

    static final RegistryObject<SoundEvent> SOUND = SOUNDS.register(
            "probe_sound",
            () -> SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath(MOD_ID, "probe_sound")));

    public ForgeOnNeoForgeContent(FMLJavaModLoadingContext context) {
        BusGroup modBus = context.getModBusGroup();
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        SOUNDS.register(modBus);
        ServerStartedEvent.BUS.addListener(ForgeOnNeoForgeContent::serverStarted);
        LOGGER.info("[{}] constructed", MOD_ID);
    }

    private static void serverStarted(ServerStartedEvent event) {
        Identifier id = Identifier.fromNamespaceAndPath(MOD_ID, "probe_block");
        Block block = BLOCK.get();
        Item item = ITEM.get();
        boolean blockRegistered = BuiltInRegistries.BLOCK.getValue(id) == block
                && BLOCK.getHolder().isPresent();
        boolean itemRegistered = BuiltInRegistries.ITEM.getValue(id) == item
                && item instanceof BlockItem blockItem
                && blockItem.getBlock() == block
                && new ItemStack(item).getItem() == item;
        ServerLevel level = event.getServer().overworld();
        BlockPos pos = new BlockPos(0, 100, 0);
        level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_ALL);
        boolean placed = level.getBlockState(pos).getBlock() == block;
        LOGGER.info(
                "[{}] block registered: {}, block item registered: {}, block placed: {}",
                MOD_ID,
                blockRegistered,
                itemRegistered,
                placed);
        Identifier soundId = Identifier.fromNamespaceAndPath(MOD_ID, "probe_sound");
        boolean soundRegistered = BuiltInRegistries.SOUND_EVENT.getValue(soundId) == SOUND.get()
                && SOUND.getHolder().isPresent()
                && SOUND.get().location().equals(soundId);
        LOGGER.info("[{}] sound event registered: {}", MOD_ID, soundRegistered);
    }
}
