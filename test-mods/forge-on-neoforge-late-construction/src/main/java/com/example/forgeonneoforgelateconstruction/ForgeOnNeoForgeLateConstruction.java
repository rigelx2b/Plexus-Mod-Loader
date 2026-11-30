package com.example.forgeonneoforgelateconstruction;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLConstructModEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge, ADR-0051 decision 54, client only: a Forge mod whose constructor reads the client's {@code
 * Minecraft}, as Simple Voice Chat and Mouse Tweaks do. On NeoForge, FML constructs mods before the {@code Minecraft}
 * exists; the host holds this one back and constructs it in {@code Minecraft}'s constructor, where MinecraftForge
 * constructs its mods. It registers a block, its block item and a creative tab holding the item with Forge's {@code
 * DeferredRegister}, and a key mapping with Forge's {@code RegisterKeyMappingsEvent}, and checks them: the block and
 * item on the integrated server, placed in the world; the tab among the game's sorted tabs, with one search tab; the key
 * mapping in the game's options, once, with the key {@code options.txt} saved for it. The tab has no items: its item
 * generator's output type is not public in the game classes the mod compiles against.
 */
@Mod(ForgeOnNeoForgeLateConstruction.MOD_ID)
public final class ForgeOnNeoForgeLateConstruction {

    static final String MOD_ID = "forge_on_neoforge_late_construction";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    private static final String KEY_NAME = "key." + MOD_ID + ".probe";

    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, MOD_ID);
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);

    static final RegistryObject<Block> BLOCK = BLOCKS.register(
            "late_block",
            () -> new Block(BlockBehaviour.Properties.of().strength(1.0F).setId(BLOCKS.key("late_block"))));
    static final RegistryObject<Item> ITEM = ITEMS.register(
            "late_block",
            () -> new BlockItem(
                    BLOCK.get(),
                    new Item.Properties().setId(ITEMS.key("late_block")).useBlockDescriptionPrefix()));
    static final RegistryObject<CreativeModeTab> TAB = TABS.register(
            "late_tab",
            () -> CreativeModeTab.builder(CreativeModeTab.Row.TOP, 0)
                    .title(Component.literal("Forge on NeoForge Late Construction"))
                    .icon(() -> new ItemStack(ITEM.get()))
                    .build());

    private static final KeyMapping KEY = new KeyMapping(KEY_NAME, GLFW.GLFW_KEY_UNKNOWN, KeyMapping.Category.MISC);

    private final AtomicBoolean clientChecked = new AtomicBoolean();

    public ForgeOnNeoForgeLateConstruction(FMLJavaModLoadingContext context) {
        Minecraft minecraft = Minecraft.getInstance();
        LOGGER.info(
                "[{}] constructed; Minecraft present: {}, pack repository present: {}",
                MOD_ID,
                minecraft != null,
                minecraft != null && minecraft.getResourcePackRepository() != null);
        BusGroup modBus = context.getModBusGroup();
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        TABS.register(modBus);
        FMLConstructModEvent.getBus(modBus)
                .addListener(event -> LOGGER.info("[{}] FMLConstructModEvent received", MOD_ID));
        RegisterKeyMappingsEvent.BUS.addListener(event -> {
            event.register(KEY);
            LOGGER.info("[{}] RegisterKeyMappingsEvent received", MOD_ID);
        });
        ServerStartedEvent.BUS.addListener(ForgeOnNeoForgeLateConstruction::serverStarted);
        TickEvent.ClientTickEvent.Post.BUS.addListener(event -> clientTick());
    }

    private static void serverStarted(ServerStartedEvent event) {
        Identifier id = Identifier.fromNamespaceAndPath(MOD_ID, "late_block");
        Block block = BLOCK.get();
        Item item = ITEM.get();
        boolean blockRegistered = BuiltInRegistries.BLOCK.getValue(id) == block;
        boolean itemRegistered = BuiltInRegistries.ITEM.getValue(id) == item && block.asItem() == item;
        ServerLevel level = event.getServer().overworld();
        BlockPos pos = new BlockPos(0, 100, 0);
        level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_ALL);
        boolean placed = level.getBlockState(pos).getBlock() == block;
        LOGGER.info(
                "[{}] block registered: {}, block item registered: {}, block placed: {}, block state id: {}",
                MOD_ID,
                blockRegistered,
                itemRegistered,
                placed,
                Block.getId(block.defaultBlockState()) > 0);
    }

    private void clientTick() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientPacketListener connection = minecraft.getConnection();
        if (minecraft.player == null || connection == null || !clientChecked.compareAndSet(false, true)) {
            return;
        }
        long inOptions = Arrays.stream(minecraft.options.keyMappings)
                .filter(mapping -> mapping.getName().equals(KEY_NAME))
                .count();
        Optional<String> saved = savedKey(minecraft.gameDirectory.toPath().resolve("options.txt"));
        LOGGER.info(
                "[{}] key mapping in the game's options {} time(s); saved key {}, key {}",
                MOD_ID,
                inOptions,
                saved.orElse("none"),
                KEY.saveString());
        CreativeModeTabs.tryRebuildTabContents(connection.enabledFeatures(), true, connection.registryAccess());
        CreativeModeTab tab = TAB.get();
        long searchTabs = CreativeModeTabs.allTabs().stream()
                .filter(candidate -> candidate == CreativeModeTabs.searchTab())
                .count();
        LOGGER.info(
                "[{}] creative tab among the sorted tabs: {}, search tabs: {}",
                MOD_ID,
                CreativeModeTabs.allTabs().contains(tab),
                searchTabs);
    }

    /** The key {@code options.txt} saved for the mapping, as the game read it at start, when it has one. */
    private static Optional<String> savedKey(Path options) {
        try {
            return Files.readAllLines(options, StandardCharsets.UTF_8).stream()
                    .filter(line -> line.startsWith("key_" + KEY_NAME + ":"))
                    .map(line -> line.substring(("key_" + KEY_NAME + ":").length()))
                    .findFirst();
        } catch (IOException e) {
            return Optional.empty();
        }
    }
}
