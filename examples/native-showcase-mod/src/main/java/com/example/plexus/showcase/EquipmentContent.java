package com.example.plexus.showcase;

import dev.plexusmodloader.api.content.ContentRegistrar;
import dev.plexusmodloader.api.content.CreativeTab;
import dev.plexusmodloader.api.content.item.ArmorEquipSound;
import dev.plexusmodloader.api.content.item.ArmorMaterialDefinition;
import dev.plexusmodloader.api.content.item.ArmorPiece;
import dev.plexusmodloader.api.content.item.ItemDefinition;
import dev.plexusmodloader.api.content.item.ItemRarity;
import dev.plexusmodloader.api.content.item.MiningTier;
import dev.plexusmodloader.api.content.item.ToolKind;
import dev.plexusmodloader.api.content.item.ToolMaterialDefinition;
import dev.plexusmodloader.api.devtools.gametest.GameTestRegistrar;
import dev.plexusmodloader.api.entity.PlayerView;
import dev.plexusmodloader.api.resource.ResourceId;
import java.util.OptionalDouble;

/**
 * Tool and armour materials: a <em>glow</em> tool set (sword and pickaxe, iron mining tier, repaired with a spark) and a
 * glow armour suit (four pieces). The same definitions run on every supported version; the game layers turn them
 * into the game's tiers and materials.
 */
final class EquipmentContent {

    static final ResourceId GLOW_SWORD = ResourceId.of(NativeShowcaseMod.MOD_ID, "glow_sword");
    static final ResourceId GLOW_PICKAXE = ResourceId.of(NativeShowcaseMod.MOD_ID, "glow_pickaxe");
    static final ResourceId GLOW_HELMET = ResourceId.of(NativeShowcaseMod.MOD_ID, "glow_helmet");
    static final ResourceId GLOW_CHESTPLATE = ResourceId.of(NativeShowcaseMod.MOD_ID, "glow_chestplate");
    static final ResourceId GLOW_LEGGINGS = ResourceId.of(NativeShowcaseMod.MOD_ID, "glow_leggings");
    static final ResourceId GLOW_BOOTS = ResourceId.of(NativeShowcaseMod.MOD_ID, "glow_boots");

    /** Iron mining tier, 200 uses, bonus 2: a sword hits for 1 + 3 + 2 = 6. */
    static final ToolMaterialDefinition GLOW_TOOLS =
            ToolMaterialDefinition.of(MiningTier.IRON, 200, 6.0f, 2.0f, 12).repairedWith(NativeShowcaseMod.SPARK);

    /** Armour points 2 + 5 + 4 + 2 = 13; piece durability is 10 times the base (helmet 110, chestplate 160). */
    static final ArmorMaterialDefinition GLOW_ARMOR = ArmorMaterialDefinition.of(
                    ResourceId.of(NativeShowcaseMod.MOD_ID, "glow"), 10, 2, 5, 4, 2, 12)
            .withEquipSound(ArmorEquipSound.IRON)
            .withToughness(1.0f, 0.0f)
            .repairedWith(NativeShowcaseMod.SPARK);

    private EquipmentContent() {}

    static void declare(ContentRegistrar content) {
        content.item("glow_sword", tool(ToolKind.SWORD));
        // Listed right after the iron pickaxe instead of at the end of the tab.
        content.item(
                "glow_pickaxe",
                ItemDefinition.builder()
                        .tool(ToolKind.PICKAXE, GLOW_TOOLS)
                        .rarity(ItemRarity.UNCOMMON)
                        .creativeTab(CreativeTab.TOOLS_AND_UTILITIES, ResourceId.minecraft("iron_pickaxe"))
                        .build());
        content.item("glow_helmet", armor(ArmorPiece.HELMET));
        content.item("glow_chestplate", armor(ArmorPiece.CHESTPLATE));
        content.item("glow_leggings", armor(ArmorPiece.LEGGINGS));
        content.item("glow_boots", armor(ArmorPiece.BOOTS));
    }

    private static ItemDefinition tool(ToolKind kind) {
        return ItemDefinition.builder()
                .tool(kind, GLOW_TOOLS)
                .rarity(ItemRarity.UNCOMMON)
                .creativeTab(CreativeTab.TOOLS_AND_UTILITIES)
                .build();
    }

    private static ItemDefinition armor(ArmorPiece piece) {
        return ItemDefinition.builder()
                .armor(piece, GLOW_ARMOR)
                .rarity(ItemRarity.UNCOMMON)
                .creativeTab(CreativeTab.COMBAT)
                .build();
    }

    static void registerTests(GameTestRegistrar tests) {
        tests.register("equipment_durability_follows_materials", test -> {
            PlayerView player = test.createMockServerPlayer();
            check(test, player, GLOW_SWORD, 200);
            check(test, player, GLOW_PICKAXE, 200);
            check(test, player, GLOW_HELMET, 110);
            check(test, player, GLOW_CHESTPLATE, 160);
            check(test, player, GLOW_LEGGINGS, 150);
            check(test, player, GLOW_BOOTS, 130);
            test.succeed();
        });
        tests.register("creative_tab_lists_items_after_the_named_item", test -> {
            java.util.List<ResourceId> tools = test.creativeTabItems(CreativeTab.TOOLS_AND_UTILITIES);
            int iron = tools.indexOf(ResourceId.minecraft("iron_pickaxe"));
            int glowPickaxe = tools.indexOf(GLOW_PICKAXE);
            int glowSword = tools.indexOf(GLOW_SWORD);
            test.assertTrue(iron >= 0, "the iron pickaxe is in the tab");
            test.assertTrue(
                    glowPickaxe == iron + 1, "the glow pickaxe follows the iron pickaxe: " + iron + ", " + glowPickaxe);
            test.assertTrue(glowSword > glowPickaxe, "the glow sword stays at the end: " + glowSword);
            test.assertTrue(
                    glowSword == tools.size() - 1 || glowSword > tools.size() - 8,
                    "the glow sword is near the end: " + glowSword);
            test.succeed();
        });
        tests.register("equipment_adds_armor_points_and_attack_damage", 40, test -> {
            PlayerView player = test.createConnectedMockPlayer();
            double armorBefore = value(player, "armor", "generic.armor");
            double attackBefore = value(player, "attack_damage", "generic.attack_damage");
            player.give(GLOW_SWORD, 1);
            equip(test, player, "armor.head", GLOW_HELMET);
            equip(test, player, "armor.chest", GLOW_CHESTPLATE);
            equip(test, player, "armor.legs", GLOW_LEGGINGS);
            equip(test, player, "armor.feet", GLOW_BOOTS);
            // The game reads equipment attributes when a player ticks.
            test.tickPlayer(player);
            double armor = value(player, "armor", "generic.armor");
            double attack = value(player, "attack_damage", "generic.attack_damage");
            // Before the world ticks: a connected player would make far-away mobs of other tests despawn.
            test.disconnect(player);
            test.assertTrue(armorBefore == 0.0, "no armour before: " + armorBefore);
            test.assertTrue(armor == 13.0, "the suit gives 13 armour points: " + armor);
            test.assertTrue(attackBefore == 1.0, "bare hands hit for 1: " + attackBefore);
            test.assertTrue(attack == 6.0, "the glow sword hits for 6: " + attack);
            test.succeed();
        });
    }

    private static void check(
            dev.plexusmodloader.api.devtools.gametest.GameTestContext test,
            PlayerView player,
            ResourceId item,
            int durability) {
        player.give(item, 1);
        int found = player.mainHandStack().maxDamage();
        test.assertTrue(found == durability, item + " lasts " + durability + " uses, found " + found);
        player.inventory().clear();
    }

    private static void equip(
            dev.plexusmodloader.api.devtools.gametest.GameTestContext test,
            PlayerView player,
            String slot,
            ResourceId item) {
        int result = test.runCommand("item replace entity " + player.uuid() + " " + slot + " with " + item);
        test.assertTrue(result > 0, "item replace " + slot + " returned " + result);
    }

    /** An attribute value, trying the 26.x name first and the 1.20.x name second. */
    private static double value(PlayerView player, String name, String oldName) {
        OptionalDouble found = lookup(player, name);
        if (found.isEmpty()) {
            found = lookup(player, oldName);
        }
        return found.orElseThrow(() -> new IllegalStateException("No attribute " + name + " or " + oldName));
    }

    private static OptionalDouble lookup(PlayerView player, String name) {
        try {
            return player.attribute(ResourceId.minecraft(name));
        } catch (IllegalArgumentException unknown) {
            return OptionalDouble.empty();
        }
    }
}
