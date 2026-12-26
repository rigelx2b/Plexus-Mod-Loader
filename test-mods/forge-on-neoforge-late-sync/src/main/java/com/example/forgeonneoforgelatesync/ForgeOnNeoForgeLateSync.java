package com.example.forgeonneoforgelatesync;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge, ADR-0051 decision 54, both sides: a Forge mod whose construction reads the client's {@code
 * Minecraft} on a client only, behind a check of Forge's side, as Simple Voice Chat does. A NeoForge client holds it back
 * and constructs it in {@code Minecraft}'s constructor; a server constructs it at FML's construct stage. It registers a
 * block and its block item with Forge's {@code DeferredRegister} (no creative tab), and logs their numeric IDs on each
 * side: on a server when it has started, on a client before and after it joins a world.
 *
 * <p>When a player logs in, the server places the block {@value #ABOVE} blocks above them and gives them one block item.
 * The client then looks for both ({@link LateSyncClient}). It finds them only when the IDs the server sends in chunk and
 * inventory packets name the same block and item on the client as on the server.
 */
@Mod(ForgeOnNeoForgeLateSync.MOD_ID)
public final class ForgeOnNeoForgeLateSync {

    static final String MOD_ID = "forge_on_neoforge_late_sync";
    static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    static final int ABOVE = 3;

    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, MOD_ID);

    static final RegistryObject<Block> BLOCK = BLOCKS.register(
            "sync_block",
            () -> new Block(BlockBehaviour.Properties.of().strength(1.0F).setId(BLOCKS.key("sync_block"))));
    static final RegistryObject<Item> ITEM = ITEMS.register(
            "sync_block",
            () -> new BlockItem(
                    BLOCK.get(),
                    new Item.Properties().setId(ITEMS.key("sync_block")).useBlockDescriptionPrefix()));

    public ForgeOnNeoForgeLateSync(FMLJavaModLoadingContext context) {
        Dist side = FMLEnvironment.dist;
        LOGGER.info("[{}] constructed on {}", MOD_ID, side);
        BusGroup modBus = context.getModBusGroup();
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        ServerStartedEvent.BUS.addListener(event -> {
            LOGGER.info("[{}] server ids: {}", MOD_ID, ids());
            LOGGER.info("[{}] every block state ID is below the state count: {}", MOD_ID, statesFit());
        });
        PlayerEvent.PlayerLoggedInEvent.BUS.addListener(event -> playerLoggedIn(event.getEntity()));
        if (side == Dist.CLIENT) {
            LateSyncClient.construct();
        }
    }

    /** The numeric IDs of the block, its default state and its item in this side's registries. */
    static String ids() {
        Block block = BLOCK.get();
        return "block " + BuiltInRegistries.BLOCK.getId(block) + ", block state "
                + Block.getId(block.defaultBlockState()) + ", item " + BuiltInRegistries.ITEM.getId(ITEM.get());
    }

    /**
     * Whether every block state's ID is below the number of states, with both numbers. Chunk sections size their global
     * palette by the state count, so an ID at or above it does not fit there.
     */
    static String statesFit() {
        int states = Block.BLOCK_STATE_REGISTRY.size();
        int highest = -1;
        for (Block block : BuiltInRegistries.BLOCK) {
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                highest = Math.max(highest, Block.getId(state));
            }
        }
        return (highest < states) + " (" + states + " states, highest ID " + highest + ")";
    }

    private static void playerLoggedIn(Player player) {
        BlockPos pos = player.blockPosition().above(ABOVE);
        boolean placed = player.level().setBlock(pos, BLOCK.get().defaultBlockState(), Block.UPDATE_ALL);
        boolean given = player.getInventory().add(new ItemStack(ITEM.get()));
        LOGGER.info(
                "[{}] player logged in: block placed {} blocks above them: {}, block item given: {}",
                MOD_ID,
                ABOVE,
                placed,
                given);
    }
}
