package com.example.plexus.showcase;

import dev.plexusmodloader.api.content.ContentRegistrar;
import dev.plexusmodloader.api.content.attribute.AttributeDefinition;
import dev.plexusmodloader.api.content.attribute.AttributeOperation;
import dev.plexusmodloader.api.content.attribute.AttributeScope;
import dev.plexusmodloader.api.devtools.gametest.GameTestContext;
import dev.plexusmodloader.api.devtools.gametest.GameTestRegistrar;
import dev.plexusmodloader.api.entity.LivingEntityView;
import dev.plexusmodloader.api.entity.PlayerView;
import dev.plexusmodloader.api.event.EventRegistry;
import dev.plexusmodloader.api.event.player.PlayerEvents;
import dev.plexusmodloader.api.resource.ResourceId;
import dev.plexusmodloader.api.world.BlockPos;
import java.util.OptionalDouble;

/**
 * Custom attributes: {@code spark_affinity}, which every living entity carries, and {@code courage}, which only
 * players carry. A game test reads, sets, and modifies them on a cow and a player; joining players get a modifier the
 * client reads back.
 */
final class AttributeContent {

    static final ResourceId SPARK_AFFINITY = ResourceId.of(NativeShowcaseMod.MOD_ID, "spark_affinity");
    static final ResourceId COURAGE = ResourceId.of(NativeShowcaseMod.MOD_ID, "courage");
    private static final ResourceId BONUS = ResourceId.of(NativeShowcaseMod.MOD_ID, "test_bonus");
    private static final ResourceId DOUBLE = ResourceId.of(NativeShowcaseMod.MOD_ID, "test_double");
    private static final ResourceId COW = ResourceId.minecraft("cow");
    /** Added to every joining player, so the client can see a synchronised value other than the default. */
    static final ResourceId WELCOME = ResourceId.of(NativeShowcaseMod.MOD_ID, "welcome_affinity");

    private AttributeContent() {}

    static void declare(ContentRegistrar content, EventRegistry events) {
        events.register(
                PlayerEvents.JOINED,
                player ->
                        player.addAttributeModifier(SPARK_AFFINITY, WELCOME, 2.0, AttributeOperation.ADD_VALUE, false));
        content.attribute(
                "spark_affinity", AttributeDefinition.of(1.0, 0.0, 10.0).withClientSync());
        content.attribute("courage", AttributeDefinition.of(0.5, 0.0, 1.0).withScope(AttributeScope.PLAYERS));
    }

    static void registerTests(GameTestRegistrar tests) {
        tests.register("mod_attributes_on_entities", 20, test -> {
            BlockPos at = test.absolute(BlockPos.of(0, 1, 0));
            LivingEntityView cow = (LivingEntityView) test.world().spawnEntity(COW, at.x() + 0.5, at.y(), at.z() + 0.5);
            expect(test, cow.attribute(SPARK_AFFINITY), 1.0, "a cow starts with the default spark affinity");
            test.assertTrue(cow.attribute(COURAGE).isEmpty(), "a cow does not carry the players-only attribute");
            expect(test, cow.attribute(ResourceId.minecraft("max_health")), 10.0, "the game's attributes stay");

            cow.setAttributeBase(SPARK_AFFINITY, 2.0);
            expect(test, cow.attributeBase(SPARK_AFFINITY), 2.0, "the base value changed");
            cow.addAttributeModifier(SPARK_AFFINITY, BONUS, 1.5, AttributeOperation.ADD_VALUE, false);
            expect(test, cow.attribute(SPARK_AFFINITY), 3.5, "an added value raises the value");
            cow.addAttributeModifier(SPARK_AFFINITY, DOUBLE, 1.0, AttributeOperation.ADD_MULTIPLIED_TOTAL, true);
            expect(test, cow.attribute(SPARK_AFFINITY), 7.0, "a total multiplier doubles it");
            cow.addAttributeModifier(SPARK_AFFINITY, BONUS, 0.5, AttributeOperation.ADD_VALUE, false);
            expect(test, cow.attribute(SPARK_AFFINITY), 5.0, "a modifier with the same ID replaces the old one");
            test.assertTrue(cow.removeAttributeModifier(SPARK_AFFINITY, DOUBLE), "the multiplier was removed");
            test.assertTrue(!cow.removeAttributeModifier(SPARK_AFFINITY, DOUBLE), "it is gone after removal");
            expect(test, cow.attribute(SPARK_AFFINITY), 2.5, "the value without the multiplier");
            cow.setAttributeBase(SPARK_AFFINITY, 50.0);
            expect(test, cow.attribute(SPARK_AFFINITY), 10.0, "the value stays inside the range");

            throwsIllegalArgument(test, () -> cow.setAttributeBase(COURAGE, 1.0), "setting an attribute the cow lacks");
            throwsIllegalArgument(
                    test,
                    () -> cow.attribute(ResourceId.of(NativeShowcaseMod.MOD_ID, "missing")),
                    "reading an unknown attribute");

            PlayerView player = test.createMockServerPlayer();
            expect(test, player.attribute(COURAGE), 0.5, "a player carries the players-only attribute");
            expect(test, player.attribute(SPARK_AFFINITY), 1.0, "a player carries the living-entity attribute");
            NativeShowcaseMod.LOGGER.info(
                    "[{}] Mod attributes verified on a cow and a player", NativeShowcaseMod.MOD_ID);
            test.succeed();
        });
    }

    private static void expect(GameTestContext test, OptionalDouble actual, double expected, String what) {
        test.assertTrue(
                actual.isPresent() && Math.abs(actual.getAsDouble() - expected) < 1.0e-9,
                what + ": expected " + expected + ", found " + actual);
    }

    private static void throwsIllegalArgument(GameTestContext test, Runnable action, String what) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        test.fail(what + " did not throw IllegalArgumentException");
    }
}
