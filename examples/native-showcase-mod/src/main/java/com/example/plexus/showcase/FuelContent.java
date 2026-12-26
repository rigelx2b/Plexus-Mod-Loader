package com.example.plexus.showcase;

import dev.plexusmodloader.api.content.ContentRegistrar;
import dev.plexusmodloader.api.content.CreativeTab;
import dev.plexusmodloader.api.content.block.BlockDefinition;
import dev.plexusmodloader.api.content.block.BlockSound;
import dev.plexusmodloader.api.content.block.state.BlockProperty;
import dev.plexusmodloader.api.content.item.ItemDefinition;
import dev.plexusmodloader.api.devtools.gametest.GameTestRegistrar;
import dev.plexusmodloader.api.devtools.gametest.TestArea;
import dev.plexusmodloader.api.entity.PlayerView;
import dev.plexusmodloader.api.resource.ResourceId;
import dev.plexusmodloader.api.world.BlockPos;
import dev.plexusmodloader.api.world.Direction;

/**
 * Fuel, composting, and flammability: an <em>ember</em> item that burns in a furnace and goes in a composter, and
 * a <em>kindling block</em> that fire spreads onto.
 */
final class FuelContent {

    static final ResourceId EMBER = ResourceId.of(NativeShowcaseMod.MOD_ID, "ember");
    static final ResourceId KINDLING = ResourceId.of(NativeShowcaseMod.MOD_ID, "kindling_block");

    private FuelContent() {}

    static void declare(ContentRegistrar content) {
        content.item(
                "ember",
                ItemDefinition.builder()
                        .fuel(800)
                        .compostable(0.5f)
                        .creativeTab(CreativeTab.INGREDIENTS)
                        .build());
        content.block(
                "kindling_block",
                BlockDefinition.builder()
                        .strength(0.5f, 0.5f)
                        .sound(BlockSound.WOOD)
                        // Planks use (5, 20); 300 makes fire take the block the first time it checks.
                        .flammable(30, 300)
                        .item(ItemDefinition.builder()
                                .creativeTab(CreativeTab.BUILDING_BLOCKS)
                                .build())
                        .build());
    }

    static void registerTests(GameTestRegistrar tests) {
        BlockPos at = BlockPos.of(0, 1, 0);
        BlockPos beside = BlockPos.of(1, 1, 0);
        BlockPos stone = BlockPos.of(2, 1, 0);
        TestArea area = new TestArea(3, 4, 1);

        tests.register("furnace_burns_mod_fuel", 40, area, test -> {
            test.setBlock(at, ResourceId.minecraft("furnace"));
            BlockPos world = test.absolute(at);
            String position = world.x() + " " + world.y() + " " + world.z();
            test.runCommand("item replace block " + position + " container.0 with minecraft:cobblestone 8");
            test.runCommand("item replace block " + position + " container.1 with " + EMBER + " 2");
            BlockProperty.BooleanProperty lit = BlockProperty.bool("lit");
            test.runAfter(10, () -> {
                test.assertTrue(test.world().stateAt(world).get(lit), "the furnace burns the mod fuel");
                test.succeed();
            });
        });
        tests.register("composter_takes_mod_item", 20, area, test -> {
            test.setBlock(beside, ResourceId.minecraft("composter"));
            PlayerView player = test.createMockServerPlayer();
            player.give(EMBER, 2);
            test.interactBlock(player, beside, Direction.UP);
            int level = test.world().stateAt(test.absolute(beside)).get(BlockProperty.integer("level", 0, 8));
            test.assertTrue(level == 1, "the composter took a layer: " + level);
            test.assertTrue(player.countItem(EMBER) == 1, "one ember is used up: " + player.countItem(EMBER));
            test.succeed();
        });
        tests.register("fire_burns_flammable_block", 120, area, test -> {
            // Fire only ticks near a player on newer versions (rule fire_spread_radius_around_player, default 128), and
            // the test area is far from any player. Each command fails harmlessly on the versions without that rule.
            test.runCommand("gamerule doFireTick true");
            test.runCommand("gamerule fire_spread_radius_around_player -1");
            test.setBlock(at, KINDLING);
            test.setBlock(at.offset(0, 1, 0), ResourceId.minecraft("fire"));
            test.setBlock(stone, ResourceId.minecraft("stone"));
            test.setBlock(stone.offset(0, 1, 0), ResourceId.minecraft("fire"));
            test.runAfter(80, () -> {
                test.assertTrue(
                        !test.world().blockAt(test.absolute(at)).equals(KINDLING),
                        "fire burned the kindling block away; above="
                                + test.world().blockAt(test.absolute(at.offset(0, 1, 0)))
                                + " stoneFire="
                                + test.world().blockAt(test.absolute(stone.offset(0, 1, 0))));
                test.assertBlock(stone, ResourceId.minecraft("stone"));
                test.runCommand("gamerule fire_spread_radius_around_player 128");
                test.succeed();
            });
        });
    }
}
