package com.example.compat.customfluid;

import java.util.Locale;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.registry.fluid.EntityFluidInteractionRegistry;
import net.fabricmc.fabric.api.registry.fluid.FluidBehavior;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.vehicle.boat.Boat;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;

/**
 * Registers a fluid of its own, sludge, with its liquid block and a Fabric API fluid behaviour in which entities drown,
 * swim and boats float. Once the server has started, it fills four pools with sludge and puts in them, without AI: a pig
 * with its eyes in the sludge (after 3 ticks: did it lose air?), a sprinting pig under the surface (after 5 ticks: does
 * it swim?), an armor stand (an entity without AI that still falls) at the top of the sludge (after 10 ticks: did it
 * sink slowly, as in water, rather than fall?) and an oak boat at the bottom and one on the surface (after 10 ticks: does
 * the one at the bottom stay there and the other float, as in water?). The same armor stand and boats in water give the
 * numbers to compare with. The armor stands and boats are ticked right where they are made, so the game test server
 * cannot stop before their lines (it did when the harness's tests ended within 10 ticks). Each result is one log line.
 */
public final class CustomFluidMod implements ModInitializer {

    static final String NAMESPACE = "fabric_custom_fluid";
    private static final String PREFIX = "[fabric_custom_fluid] ";
    private static final TagKey<Fluid> SLUDGE_TAG =
            TagKey.create(Registries.FLUID, Identifier.fromNamespaceAndPath(NAMESPACE, "sludge"));
    private static final int TICKS = 3;
    private static final int SWIM_TICKS = 5;
    private static final int SETTLE_TICKS = 10;

    static SludgeFluid.Source source;
    static SludgeFluid.Flowing flowing;
    static Block block;

    private static Pig pig;
    private static Pig swimmer;
    private static ArmorStand sinker;
    private static double sinkerStartY;
    private static Boat boat;
    private static double boatStartY;
    private static Boat waterBoat;
    private static Boat surfaceBoat;
    private static Boat waterSurfaceBoat;
    private static double surfaceStartY;
    private static ArmorStand waterSinker;
    private static int ticks = -1;
    private static volatile int[] drowningPool = new int[3];

    @Override
    public void onInitialize() {
        source = Registry.register(
                BuiltInRegistries.FLUID,
                Identifier.fromNamespaceAndPath(NAMESPACE, "sludge"),
                new SludgeFluid.Source());
        flowing = Registry.register(
                BuiltInRegistries.FLUID,
                Identifier.fromNamespaceAndPath(NAMESPACE, "flowing_sludge"),
                new SludgeFluid.Flowing());
        ResourceKey<Block> blockKey =
                ResourceKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(NAMESPACE, "sludge"));
        block = Registry.register(
                BuiltInRegistries.BLOCK,
                blockKey,
                new LiquidBlock(
                        source,
                        BlockBehaviour.Properties.of()
                                .setId(blockKey)
                                .noCollision()
                                .strength(100.0F)
                                .noLootTable()
                                .liquid()
                                .replaceable()) {});
        EntityFluidInteractionRegistry.register(
                SLUDGE_TAG,
                FluidBehavior.simple()
                        .enableDrowning(true)
                        .makeMobsFloat(false)
                        .allowSwimming(true)
                        .allowBoats(true)
                        .build());
        ServerLifecycleEvents.SERVER_STARTED.register(CustomFluidMod::onServerStarted);
        ServerTickEvents.END_SERVER_TICK.register(CustomFluidMod::onEndTick);
    }

    private static void onServerStarted(MinecraftServer server) {
        ServerLevel level = server.overworld();
        // Every pool is in chunk 0, 0, where entities tick on the game test server; they do not one chunk further.
        level.getChunk(0, 0);
        // Above the blocks the other Fabric API test mods place at the minimum height + 200 near the origin.
        int floor = level.getMinY() + 220;
        BlockPos drowning = pool(level, new BlockPos(7, floor, 7));
        drowningPool = new int[] {drowning.getX(), drowning.getY(), drowning.getZ()};
        pig = pig(level, drowning.getX() + 0.5, drowning.getY(), drowning.getZ() + 0.5);
        System.out.println(PREFIX + "pig air supply before: " + pig.getAirSupply() + " of " + pig.getMaxAirSupply());

        BlockPos swimming = pool(level, new BlockPos(2, floor, 2));
        swimmer = pig(level, swimming.getX() + 0.5, swimming.getY(), swimming.getZ() + 0.5);
        swimmer.setSprinting(true);

        BlockPos sinking = pool(level, new BlockPos(7, floor, 2));
        sinkerStartY = sinking.getY() + 3.0;
        sinker = EntityTypes.ARMOR_STAND.create(level, EntitySpawnReason.COMMAND);
        sinker.setPos(sinking.getX() + 0.5, sinkerStartY, sinking.getZ() + 0.5);
        level.addFreshEntity(sinker);

        BlockPos floating = pool(level, new BlockPos(12, floor, 2));
        boat = EntityTypes.OAK_BOAT.create(level, EntitySpawnReason.COMMAND);
        boatStartY = floating.getY();
        boat.setPos(floating.getX() + 0.5, boatStartY, floating.getZ() + 0.5);
        level.addFreshEntity(boat);

        // The same boat and armor stand in water, to compare with.
        BlockPos waterFloating = pool(level, new BlockPos(12, floor, 7), Blocks.WATER.defaultBlockState());
        waterBoat = EntityTypes.OAK_BOAT.create(level, EntitySpawnReason.COMMAND);
        waterBoat.setPos(waterFloating.getX() + 0.5, boatStartY, waterFloating.getZ() + 0.5);
        level.addFreshEntity(waterBoat);
        // Boats put on the surface of sludge and of water: both should stay afloat.
        surfaceStartY = floor + 3.5;
        BlockPos sludgeSurface = pool(level, new BlockPos(2, floor, 12));
        surfaceBoat = EntityTypes.OAK_BOAT.create(level, EntitySpawnReason.COMMAND);
        surfaceBoat.setPos(sludgeSurface.getX() + 0.5, surfaceStartY, sludgeSurface.getZ() + 0.5);
        level.addFreshEntity(surfaceBoat);
        BlockPos waterSurface = pool(level, new BlockPos(7, floor, 12), Blocks.WATER.defaultBlockState());
        waterSurfaceBoat = EntityTypes.OAK_BOAT.create(level, EntitySpawnReason.COMMAND);
        waterSurfaceBoat.setPos(waterSurface.getX() + 0.5, surfaceStartY, waterSurface.getZ() + 0.5);
        level.addFreshEntity(waterSurfaceBoat);
        BlockPos waterSinking = pool(level, new BlockPos(2, floor, 7), Blocks.WATER.defaultBlockState());
        waterSinker = EntityTypes.ARMOR_STAND.create(level, EntitySpawnReason.COMMAND);
        waterSinker.setPos(waterSinking.getX() + 0.5, sinkerStartY, waterSinking.getZ() + 0.5);
        level.addFreshEntity(waterSinker);
        settle();
        ticks = 0;
    }

    /** Ticks the armor stands and boats {@code SETTLE_TICKS} times, as the level would, and names where they went. */
    private static void settle() {
        Entity[] settling = {sinker, waterSinker, boat, waterBoat, surfaceBoat, waterSurfaceBoat};
        for (int tick = 0; tick < SETTLE_TICKS; tick++) {
            for (Entity entity : settling) {
                entity.tickCount++;
                entity.tick();
            }
        }
        double sunk = sinkerStartY - sinker.getY();
        System.out.println(
                PREFIX + "armor stand sank less than a block in sludge in " + SETTLE_TICKS + " ticks: " + (sunk < 1.0));
        System.out.println(PREFIX + "armor stand sank " + String.format(Locale.ROOT, "%.2f", sunk) + " blocks"
                + " (in water: " + String.format(Locale.ROOT, "%.2f", sinkerStartY - waterSinker.getY()) + ")");
        double rose = boat.getY() - boatStartY;
        double waterRose = waterBoat.getY() - boatStartY;
        System.out.println(PREFIX + "boat at the bottom of sludge stays there as in water after " + SETTLE_TICKS
                + " ticks: " + (Math.abs(rose - waterRose) < 0.1));
        System.out.println(PREFIX + "boat at the bottom rose " + String.format(Locale.ROOT, "%.2f", rose)
                + " blocks (in water: " + String.format(Locale.ROOT, "%.2f", waterRose) + ")");
        double surfaceY = surfaceBoat.getY() - surfaceStartY;
        double waterSurfaceY = waterSurfaceBoat.getY() - surfaceStartY;
        System.out.println(PREFIX + "boat on the surface of sludge floats as on water after " + SETTLE_TICKS
                + " ticks: " + (surfaceY > -0.5 && Math.abs(surfaceY - waterSurfaceY) < 0.2));
        System.out.println(PREFIX + "boat on the surface moved " + String.format(Locale.ROOT, "%.2f", surfaceY)
                + " blocks (on water: " + String.format(Locale.ROOT, "%.2f", waterSurfaceY) + ")");
        for (Entity entity : settling) {
            entity.discard();
        }
    }

    /** The floor block of the pool where entities drown, for the client probe ({@link CustomFluidClient}). */
    static int[] drowningPool() {
        return drowningPool.clone();
    }

    /** A stone basin four blocks deep around {@code center} (its floor), filled with sludge sources; returns it. */
    private static BlockPos pool(ServerLevel level, BlockPos center) {
        return pool(level, center, block.defaultBlockState());
    }

    private static BlockPos pool(ServerLevel level, BlockPos center, BlockState fill) {
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                for (int y = -1; y <= 3; y++) {
                    BlockPos pos = center.offset(x, y, z);
                    boolean wall = y == -1 || Math.abs(x) == 2 || Math.abs(z) == 2;
                    level.setBlockAndUpdate(pos, wall ? Blocks.STONE.defaultBlockState() : fill);
                }
            }
        }
        return center;
    }

    private static Pig pig(ServerLevel level, double x, double y, double z) {
        Pig created = EntityTypes.PIG.create(level, EntitySpawnReason.COMMAND);
        created.setNoAi(true);
        created.setPos(x, y, z);
        level.addFreshEntity(created);
        return created;
    }

    private static void onEndTick(MinecraftServer server) {
        if (ticks < 0) {
            return;
        }
        ticks++;
        if (ticks == TICKS) {
            System.out.println(PREFIX + "pig eyes in fabric_custom_fluid:sludge: " + pig.isEyeInFluid(SLUDGE_TAG));
            System.out.println(PREFIX + "pig lost air in sludge after " + TICKS + " ticks: "
                    + (pig.getAirSupply() < pig.getMaxAirSupply()));
            pig.discard();
        }
        if (ticks == SWIM_TICKS) {
            System.out.println(
                    PREFIX + "sprinting pig swims in sludge after " + SWIM_TICKS + " ticks: " + swimmer.isSwimming());
            swimmer.discard();
            ticks = -1;
        }
    }
}
