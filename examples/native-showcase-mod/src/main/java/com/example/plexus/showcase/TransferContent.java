package com.example.plexus.showcase;

import dev.plexusmodloader.api.devtools.gametest.GameTestRegistrar;
import dev.plexusmodloader.api.devtools.gametest.TestArea;
import dev.plexusmodloader.api.resource.ResourceId;
import dev.plexusmodloader.api.transfer.FluidStorage;
import dev.plexusmodloader.api.transfer.ItemStorage;
import dev.plexusmodloader.api.world.BlockPos;
import dev.plexusmodloader.api.world.Direction;

/** Item and fluid transfer: a chest, a furnace seen from its sides, and a cauldron. */
final class TransferContent {

    private static final ResourceId COBBLESTONE = ResourceId.minecraft("cobblestone");
    private static final ResourceId COAL = ResourceId.minecraft("coal");
    private static final ResourceId IRON_ORE = ResourceId.minecraft("iron_ore");
    private static final ResourceId WATER = ResourceId.minecraft("water");
    private static final ResourceId LAVA = ResourceId.minecraft("lava");
    private static final ResourceId POWDER_SNOW = ResourceId.minecraft("powder_snow");

    private TransferContent() {}

    static void registerTests(GameTestRegistrar tests) {
        TestArea area = new TestArea(3, 3, 1);

        tests.register("item_storage_of_a_chest", 10, area, test -> {
            BlockPos chest = BlockPos.of(0, 1, 0);
            test.setBlock(chest, ResourceId.minecraft("chest"));
            ItemStorage storage = test.world()
                    .itemStorage(test.absolute(chest), Direction.UP)
                    .orElseThrow(() -> new AssertionError("a chest has an item storage"));
            test.assertTrue(storage.slotCount() == 27, "a chest has 27 slots: " + storage.slotCount());
            test.assertTrue(storage.stackAt(0).isEmpty(), "the chest starts empty");

            test.assertTrue(storage.insert(COBBLESTONE, 100, true) == 100, "100 cobblestone would fit");
            test.assertTrue(storage.stackAt(0).isEmpty(), "a simulated insert changes nothing");
            test.assertTrue(storage.insert(COBBLESTONE, 100, false) == 100, "100 cobblestone went in");
            test.assertTrue(
                    storage.stackAt(0).count() == 64 && storage.stackAt(1).count() == 36,
                    "a full stack, then the rest: " + storage.stackAt(0) + " " + storage.stackAt(1));
            test.assertTrue(
                    storage.stackAt(0).item().equals(COBBLESTONE), "the stack is cobblestone: " + storage.stackAt(0));

            test.assertTrue(storage.extract(COBBLESTONE, 30, true) == 30, "30 could be taken");
            test.assertTrue(storage.extract(COBBLESTONE, 30, false) == 30, "30 were taken");
            test.assertTrue(storage.extract(COAL, 5, false) == 0, "there is no coal to take");
            // 100 - 30 = 70 cobblestone are in; the chest holds 27 * 64 = 1728.
            int room = storage.insert(COBBLESTONE, 5000, true);
            test.assertTrue(room == 1728 - 70, "the room left is 1658: " + room);

            test.assertTrue(
                    test.world()
                            .itemStorage(test.absolute(BlockPos.of(2, 1, 0)), Direction.UP)
                            .isEmpty(),
                    "air holds no items");
            boolean refused = false;
            try {
                storage.insert(ResourceId.of("native_showcase", "no_such_item"), 1, true);
            } catch (IllegalArgumentException expected) {
                refused = true;
            }
            test.assertTrue(refused, "an item that is not registered is refused");
            test.succeed();
        });

        tests.register("item_storage_of_a_furnace_by_side", 10, area, test -> {
            BlockPos furnace = BlockPos.of(0, 1, 0);
            test.setBlock(furnace, ResourceId.minecraft("furnace"));
            BlockPos at = test.absolute(furnace);
            ItemStorage top = test.world().itemStorage(at, Direction.UP).orElseThrow();
            ItemStorage side = test.world().itemStorage(at, Direction.NORTH).orElseThrow();
            ItemStorage bottom = test.world().itemStorage(at, Direction.DOWN).orElseThrow();
            test.assertTrue(top.slotCount() == 1, "the top offers the input slot: " + top.slotCount());
            test.assertTrue(side.slotCount() == 1, "a side offers the fuel slot: " + side.slotCount());
            test.assertTrue(bottom.slotCount() == 2, "the bottom offers result and fuel: " + bottom.slotCount());

            test.assertTrue(side.insert(IRON_ORE, 4, false) == 0, "a side takes fuel only, not ore");
            test.assertTrue(side.insert(COAL, 3, false) == 3, "a side takes coal as fuel");
            test.assertTrue(top.insert(IRON_ORE, 5, false) == 5, "the top takes ore");
            test.assertTrue(top.stackAt(0).item().equals(IRON_ORE), "the ore is in the input slot");
            test.assertTrue(bottom.extract(COAL, 3, false) == 0, "the bottom does not give fuel back");
            test.assertTrue(top.extract(IRON_ORE, 2, false) == 2, "the top gives ore back");
            test.assertTrue(top.stackAt(0).count() == 3, "three ore are left: " + top.stackAt(0));
            test.succeed();
        });

        tests.register("fluid_storage_of_a_cauldron", 10, area, test -> {
            BlockPos cauldron = BlockPos.of(0, 1, 0);
            test.setBlock(cauldron, ResourceId.minecraft("cauldron"));
            BlockPos at = test.absolute(cauldron);
            FluidStorage storage = test.world().fluidStorage(at).orElseThrow(() -> new AssertionError("cauldron"));
            test.assertTrue(storage.amount() == 0, "an empty cauldron holds nothing");
            test.assertTrue(storage.capacity() == FluidStorage.DROPLETS_PER_BUCKET, "it holds a bucket");

            test.assertTrue(
                    storage.insert(WATER, 100_000, true) == 3 * FluidStorage.DROPLETS_PER_LEVEL,
                    "only whole levels fit: three of them");
            test.assertBlock(cauldron, ResourceId.minecraft("cauldron"));
            test.assertTrue(storage.insert(WATER, 54_000, false) == 54_000, "two levels of water went in");
            test.assertBlock(cauldron, ResourceId.minecraft("water_cauldron"));
            test.assertTrue(
                    storage.fluid().equals(WATER) && storage.amount() == 54_000,
                    "water, two levels: " + storage.fluid() + " " + storage.amount());
            test.assertTrue(storage.insert(LAVA, 81_000, false) == 0, "lava does not mix with water");
            test.assertTrue(storage.insert(WATER, 100_000, false) == 27_000, "one level of room was left");
            test.assertTrue(storage.extract(POWDER_SNOW, 27_000, false) == 0, "no powder snow to take");
            test.assertTrue(storage.extract(WATER, 40_000, false) == 27_000, "40000 droplets give one whole level");
            test.assertTrue(storage.extract(WATER, 1_000_000, false) == 54_000, "the rest comes out");
            test.assertBlock(cauldron, ResourceId.minecraft("cauldron"));

            test.assertTrue(storage.insert(LAVA, 81_000, false) == 81_000, "lava fills a cauldron at once");
            test.assertBlock(cauldron, ResourceId.minecraft("lava_cauldron"));
            test.assertTrue(storage.fluid().equals(LAVA) && storage.amount() == 81_000, "lava, full");
            test.assertTrue(storage.extract(LAVA, 40_000, false) == 0, "lava comes out whole or not at all");
            test.assertTrue(storage.extract(LAVA, 81_000, false) == 81_000, "a bucket of lava came out");
            test.assertBlock(cauldron, ResourceId.minecraft("cauldron"));

            BlockPos stone = BlockPos.of(1, 1, 0);
            test.setBlock(stone, ResourceId.minecraft("stone"));
            test.assertTrue(test.world().fluidStorage(test.absolute(stone)).isEmpty(), "stone holds no fluid");
            test.succeed();
        });
    }
}
