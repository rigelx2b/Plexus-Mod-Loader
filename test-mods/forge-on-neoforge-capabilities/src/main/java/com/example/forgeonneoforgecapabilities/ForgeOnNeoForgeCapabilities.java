package com.example.forgeonneoforgecapabilities;

import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.common.world.BiomeModifier;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge's block entity capabilities next to NeoForge, in both directions, and Forge's biome and loot modifiers, once the
 * server has started (ADR-0051 169, 170). Each result is one log line that {@code forgeOnNeoForgeCapabilities} expects.
 */
@Mod(ForgeOnNeoForgeCapabilities.MOD_ID)
public final class ForgeOnNeoForgeCapabilities {

    static final String MOD_ID = "forge_on_neoforge_capabilities";

    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    private static final DeferredRegister<MapCodec<? extends IGlobalLootModifier>> LOOT =
            DeferredRegister.create(ForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, MOD_ID);
    private static final DeferredRegister<MapCodec<? extends BiomeModifier>> BIOMES =
            DeferredRegister.create(ForgeRegistries.Keys.BIOME_MODIFIER_SERIALIZERS, MOD_ID);
    private static final BlockPos CHEST = new BlockPos(100, 120, 100);
    private static final BlockPos HOPPER = new BlockPos(104, 120, 100);
    /** Sets the block without telling its neighbours, so that a comparator stays without support. */
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    public ForgeOnNeoForgeCapabilities(FMLJavaModLoadingContext context) {
        BusGroup modBus = context.getModBusGroup();
        LOOT.register("extra", () -> ExtraItem.CODEC);
        BIOMES.register("warm", () -> Warm.CODEC);
        LOOT.register(modBus);
        BIOMES.register(modBus);
        BlockCapabilities.listen();
        ServerStartedEvent.BUS.addListener(event -> check(event.getServer().overworld()));
    }

    private static void check(ServerLevel level) {
        chest(level);
        hopper(level);
        Totals.check(level, LOGGER);
        List<ItemStack> drops = Block.getDrops(Blocks.DIRT.defaultBlockState(), level, CHEST, null);
        LOGGER.info(
                "[{}] loot of dirt: {}",
                MOD_ID,
                drops.stream()
                        .map(stack ->
                                BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath())
                        .sorted()
                        .collect(Collectors.joining(", ")));
        LOGGER.info(
                "[{}] temperature of the plains: {}",
                MOD_ID,
                level.registryAccess()
                        .lookupOrThrow(Registries.BIOME)
                        .getOrThrow(Biomes.PLAINS)
                        .value()
                        .getBaseTemperature());
    }

    /** Forge asks: vanilla's chest answers through NeoForge's lookup, and keeps what a Forge mod attached. */
    private static void chest(ServerLevel level) {
        BlockState state = Blocks.CHEST.defaultBlockState();
        level.setBlock(CHEST, state, QUIET);
        BlockEntity chest = level.getBlockEntity(CHEST);
        ItemStack stone = new ItemStack(Items.STONE, 5);
        int simulated = BlockCapabilities.insert(chest, stone, true);
        int before = stones(chest);
        int left = BlockCapabilities.insert(chest, stone, false);
        LOGGER.info(
                "[{}] chest: simulated left {} with {} stored, inserted left {} with {} stored",
                MOD_ID,
                simulated,
                before,
                left,
                stones(chest));
        String first = BlockCapabilities.read(chest);
        BlockCapabilities.write(chest, "kept");
        CompoundTag saved = chest.saveWithFullMetadata(level.registryAccess());
        BlockEntity loaded = BlockEntity.loadStatic(CHEST, state, saved, level.registryAccess());
        LOGGER.info("[{}] note: first {}, loaded {}", MOD_ID, first, BlockCapabilities.read(loaded));
        level.setBlock(CHEST, Blocks.AIR.defaultBlockState(), QUIET);
        LOGGER.info("[{}] note of a removed chest: {}", MOD_ID, BlockCapabilities.read(chest));
    }

    private static int stones(BlockEntity chest) {
        return ((net.minecraft.world.Container) chest).countItem(Items.STONE);
    }

    /** NeoForge asks: a hopper takes an item out of a Forge mod's block entity above it. */
    private static void hopper(ServerLevel level) {
        BlockState state = Blocks.COMPARATOR.defaultBlockState();
        level.setBlock(HOPPER, Blocks.HOPPER.defaultBlockState(), QUIET);
        level.setBlock(HOPPER.above(), state, QUIET);
        StoreBlockEntity store = new StoreBlockEntity(
                BuiltInRegistries.BLOCK_ENTITY_TYPE.getValue(Identifier.withDefaultNamespace("comparator")),
                HOPPER.above(),
                state,
                new ItemStack(Items.APPLE, 3));
        level.setBlockEntity(store);
        HopperBlockEntity hopper = (HopperBlockEntity) level.getBlockEntity(HOPPER);
        boolean moved = HopperBlockEntity.suckInItems(level, hopper);
        LOGGER.info(
                "[{}] hopper: moved {}, {} apple(s) in it, {} left above, energy {}",
                MOD_ID,
                moved,
                hopper.countItem(Items.APPLE),
                store.left(),
                BlockCapabilities.energy(store));
        level.removeBlockEntity(HOPPER.above());
        LOGGER.info("[{}] the mod's own invalidateCaps ran: {}", MOD_ID, store.invalidated());
        level.setBlock(HOPPER.above(), Blocks.AIR.defaultBlockState(), QUIET);
        level.setBlock(HOPPER, Blocks.AIR.defaultBlockState(), QUIET);
    }
}
