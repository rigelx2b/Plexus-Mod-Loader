package com.example.vml.showcase;

import dev.voidmodloader.api.devtools.gametest.GameTestRegistrar;
import dev.voidmodloader.api.entity.PlayerView;
import dev.voidmodloader.api.resource.ResourceId;
import dev.voidmodloader.api.world.BlockPos;

/**
 * In-game tests for the showcase. Run them with {@code gradlew :vml-bootstrap:nativeApiGameTests}
 * (the game test server) or {@code /test runmultiple native_showcase:*} in a world.
 */
final class ShowcaseGameTests {

    private static final BlockPos ABOVE_ORIGIN = BlockPos.of(0, 1, 0);

    private ShowcaseGameTests() {}

    static void register(GameTestRegistrar tests) {
        tests.register("content_is_registered", test -> {
            test.assertTrue(NativeShowcaseMod.glowBlock.isRegistered(), "glow block handle is registered");
            test.assertTrue(NativeShowcaseMod.spark.isRegistered(), "spark handle is registered");
            test.succeed();
        });
        tests.register("place_glow_block", test -> {
            test.setBlock(ABOVE_ORIGIN, NativeShowcaseMod.GLOW_BLOCK);
            test.assertBlock(ABOVE_ORIGIN, NativeShowcaseMod.GLOW_BLOCK);
            test.succeed();
        });
        tests.register("using_glow_block_gives_spark", test -> {
            test.setBlock(ABOVE_ORIGIN, NativeShowcaseMod.GLOW_BLOCK);
            PlayerView player = test.createMockPlayer();
            test.useBlock(ABOVE_ORIGIN, player);
            test.assertTrue(
                    player.countItem(NativeShowcaseMod.SPARK) == 1,
                    "expected 1 spark, found " + player.countItem(NativeShowcaseMod.SPARK));
            test.succeed();
        });
        tests.register("give_food_item", test -> {
            PlayerView player = test.createMockPlayer();
            player.give(NativeShowcaseMod.STAR_FRUIT, 3);
            test.assertTrue(player.countItem(NativeShowcaseMod.STAR_FRUIT) == 3, "player has 3 star fruit");
            test.succeed();
        });
        tests.register("world_view_reads_and_writes", test -> {
            BlockPos absolute = test.absolute(ABOVE_ORIGIN);
            test.assertTrue(test.world().setBlock(absolute, ResourceId.minecraft("stone")), "block changed");
            test.assertTrue(
                    test.world().blockAt(absolute).equals(ResourceId.minecraft("stone")),
                    "world view reads " + test.world().blockAt(absolute));
            test.assertBlock(ABOVE_ORIGIN, ResourceId.minecraft("stone"));
            test.succeed();
        });
        tests.register("command_returns_sum", test -> {
            int result = test.runCommand("showcase add 2 3");
            test.assertTrue(result == 5, "/showcase add 2 3 returned " + result);
            test.succeed();
        });
        tests.register("loot_table_comes_from_mod_jar", test -> {
            int dropped = test.runCommand("loot spawn ~ ~2 ~ loot native_showcase:blocks/glow_block");
            test.assertTrue(dropped == 1, "the mod's loot table dropped " + dropped + " item stack(s)");
            test.succeed();
        });
        tests.register("tag_comes_from_mod_jar", test -> {
            test.setBlock(ABOVE_ORIGIN, NativeShowcaseMod.GLOW_BLOCK);
            int matches = test.runCommand("execute if block ~ ~1 ~ #minecraft:mineable/pickaxe");
            test.assertTrue(matches == 1, "glow block is in #minecraft:mineable/pickaxe");
            test.succeed();
        });
        tests.register("delayed_assertion", 20, test -> {
            test.setBlock(ABOVE_ORIGIN, NativeShowcaseMod.GLOW_BLOCK);
            test.runAfter(5, () -> {
                test.assertBlock(ABOVE_ORIGIN, NativeShowcaseMod.GLOW_BLOCK);
                test.succeed();
            });
        });
    }
}
