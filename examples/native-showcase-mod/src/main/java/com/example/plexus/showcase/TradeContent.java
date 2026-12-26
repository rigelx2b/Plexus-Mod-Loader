package com.example.plexus.showcase;

import dev.plexusmodloader.api.devtools.gametest.GameTestRegistrar;
import dev.plexusmodloader.api.devtools.gametest.TestArea;
import dev.plexusmodloader.api.resource.ResourceId;
import dev.plexusmodloader.api.trade.TradeOffer;
import dev.plexusmodloader.api.trade.TradeRegistrar;
import java.util.List;
import java.util.function.Supplier;

/**
 * Trades mods add to villagers and the wandering trader. They join the pools the game draws from, so a villager of that
 * profession and level offers them some of the time: the tests draw many villagers until the trade shows up.
 */
final class TradeContent {

    private static final ResourceId EMERALD = ResourceId.minecraft("emerald");
    private static final ResourceId FARMER = ResourceId.minecraft("farmer");
    private static final ResourceId TOOLSMITH = ResourceId.minecraft("toolsmith");
    private static final ResourceId BREAD = ResourceId.minecraft("bread");
    private static final ResourceId KELP = ResourceId.minecraft("kelp");

    /** Three sparks buy two star fruit from a novice farmer. */
    static final TradeOffer FARMER_TRADE = TradeOffer.of(NativeShowcaseMod.SPARK, 3, NativeShowcaseMod.STAR_FRUIT, 2)
            .withMaxUses(7)
            .withExperience(3)
            .withPriceMultiplier(0.1f);

    /** Five emeralds and a spark buy four glow blocks from an apprentice toolsmith (two payment items). */
    static final TradeOffer TOOLSMITH_TRADE = TradeOffer.of(EMERALD, 5, NativeShowcaseMod.GLOW_BLOCK, 4)
            .withSecondBuy(NativeShowcaseMod.SPARK, 1)
            .withMaxUses(5);

    /** The wandering trader's common pool. */
    static final TradeOffer COMMON_TRADE = TradeOffer.of(EMERALD, 1, NativeShowcaseMod.SPARK, 2);

    /** The wandering trader's rare pool. */
    static final TradeOffer RARE_TRADE = TradeOffer.of(EMERALD, 8, NativeShowcaseMod.STAR_FRUIT, 1);

    /** How many villagers the tests draw before they give up; a trade is drawn with a chance of about one in seven. */
    private static final int DRAWS = 600;

    private TradeContent() {}

    static void declare(TradeRegistrar trades) {
        trades.addVillagerTrade(FARMER, 1, FARMER_TRADE);
        trades.addVillagerTrade(TOOLSMITH, 2, TOOLSMITH_TRADE);
        trades.addWanderingTrade(COMMON_TRADE, false);
        trades.addWanderingTrade(RARE_TRADE, true);
        // Things that are not installed: logged with PLEXUS-TRADE-001 and skipped, the server still starts.
        trades.addVillagerTrade(
                ResourceId.of("not_installed", "chef"), 1, TradeOffer.of(EMERALD, 1, NativeShowcaseMod.SPARK, 1));
        trades.addVillagerTrade(FARMER, 1, TradeOffer.of(EMERALD, 1, ResourceId.of("not_installed", "gem"), 1));
        // The game's own trades can go: novice farmers no longer sell bread, the wandering trader no longer sells kelp.
        // A removal of something that does not exist is logged with PLEXUS-TRADE-005 and skipped.
        trades.removeVillagerTrades(FARMER, 1, BREAD);
        trades.removeWanderingTrades(KELP);
        trades.removeVillagerTrades(FARMER, 0, ResourceId.of("not_installed", "gem"));
    }

    static void registerTests(GameTestRegistrar tests) {
        TestArea area = new TestArea(1, 1, 1);

        tests.register("villager_trades_join_the_pool", 100, area, test -> {
            test.assertTrue(
                    drawsUntil(() -> test.villagerOffers(FARMER, 1), FARMER_TRADE),
                    "a novice farmer offers the added trade after some draws");
            test.assertTrue(
                    drawsUntil(() -> test.villagerOffers(TOOLSMITH, 2), TOOLSMITH_TRADE),
                    "an apprentice toolsmith offers the added trade with two payment items");

            List<TradeOffer> farmer = test.villagerOffers(FARMER, 1);
            test.assertTrue(!farmer.isEmpty(), "the farmer still offers the game's own trades: " + farmer);
            test.assertTrue(
                    farmer.stream()
                            .noneMatch(offer -> offer.sell().item().namespace().equals("not_installed")),
                    "the trade for an item that does not exist was skipped: " + farmer);
            for (int i = 0; i < 40; i++) {
                test.assertTrue(
                        !test.villagerOffers(FARMER, 2).contains(FARMER_TRADE),
                        "the trade is only in the pool of level 1");
                test.assertTrue(
                        !test.villagerOffers(TOOLSMITH, 1).contains(TOOLSMITH_TRADE),
                        "the toolsmith trade is only in the pool of level 2");
            }
            boolean refused = false;
            try {
                test.villagerOffers(ResourceId.of("not_installed", "chef"), 1);
            } catch (IllegalArgumentException expected) {
                refused = true;
            }
            test.assertTrue(refused, "a profession that is not registered is refused");
            test.succeed();
        });

        tests.register("wandering_trader_trades_join_the_pools", 100, area, test -> {
            test.assertTrue(
                    drawsUntil(test::wanderingTraderOffers, COMMON_TRADE),
                    "the wandering trader offers the common trade after some draws");
            test.assertTrue(
                    drawsUntil(test::wanderingTraderOffers, RARE_TRADE),
                    "the wandering trader offers the rare trade after some draws");
            test.assertTrue(!test.wanderingTraderOffers().isEmpty(), "the trader still has its own trades");
            test.succeed();
        });

        tests.register("vanilla_trades_can_be_removed", 100, area, test -> {
            test.assertTrue(
                    !everGives(() -> test.villagerOffers(FARMER, 1), BREAD),
                    "no novice farmer sells bread after the removal");
            test.assertTrue(
                    everGives(() -> test.villagerOffers(FARMER, 1), EMERALD),
                    "novice farmers still buy crops for emeralds (the other trades stay)");
            test.assertTrue(!everGives(test::wanderingTraderOffers, KELP), "the wandering trader no longer sells kelp");
            test.assertTrue(!test.wanderingTraderOffers().isEmpty(), "the trader still has its other trades");
            test.succeed();
        });
    }

    /** Draws many times and reports whether any offer gives {@code item}. */
    private static boolean everGives(Supplier<List<TradeOffer>> draw, ResourceId item) {
        for (int i = 0; i < DRAWS; i++) {
            if (draw.get().stream().anyMatch(offer -> offer.sell().item().equals(item))) {
                return true;
            }
        }
        return false;
    }

    /** Draws until an offer equals {@code wanted}; the pools are random. */
    private static boolean drawsUntil(Supplier<List<TradeOffer>> draw, TradeOffer wanted) {
        for (int i = 0; i < DRAWS; i++) {
            if (draw.get().contains(wanted)) {
                return true;
            }
        }
        return false;
    }
}
