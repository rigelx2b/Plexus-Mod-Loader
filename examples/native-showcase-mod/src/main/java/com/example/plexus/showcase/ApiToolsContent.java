package com.example.plexus.showcase;

import dev.plexusmodloader.api.config.ConfigSpec;
import dev.plexusmodloader.api.devtools.gametest.GameTestRegistrar;
import dev.plexusmodloader.api.devtools.gametest.TestArea;
import dev.plexusmodloader.api.lifecycle.ModContext;
import dev.plexusmodloader.api.registry.ModRegistry;
import dev.plexusmodloader.api.resource.ResourceId;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

/** Tools that need no game types: a typed config file and a registry the mod owns. */
final class ApiToolsContent {

    /** A spell: plain Java data kept in the mod's own registry. */
    record Spell(String name, int manaCost) {}

    static final ResourceId SPELLS = ResourceId.of(NativeShowcaseMod.MOD_ID, "spells");
    static final ResourceId SPARK_SPELL = ResourceId.of(NativeShowcaseMod.MOD_ID, "spark");
    static final ResourceId GLOW_SPELL = ResourceId.of(NativeShowcaseMod.MOD_ID, "glow");

    static ModRegistry<Spell> spells;
    static ConfigSpec.Value<Integer> maxGolems;
    static ConfigSpec.Value<String> motd;
    static List<String> configWarnings = List.of();

    private ApiToolsContent() {}

    static void declare(ModContext mod) {
        // A registry the mod owns. Other mods find it with ModRegistry.find and add their own spells until it freezes.
        spells = ModRegistry.find(SPELLS, Spell.class).orElseGet(() -> ModRegistry.create(SPELLS, Spell.class));
        if (!spells.isFrozen()) {
            spells.register(SPARK_SPELL, new Spell("Spark", 2));
            spells.register(GLOW_SPELL, new Spell("Glow", 5));
            spells.freeze();
        }

        ConfigSpec.Builder config = ConfigSpec.builder();
        maxGolems = config.comment("How many golems the showcase lets a player keep.")
                .intValue("max_golems", 3, 0, 20);
        motd = config.stringValue("motd", "Welcome to the showcase");
        try {
            configWarnings = config.build().load(mod.configDirectory().resolve("showcase-settings.properties"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static void registerTests(GameTestRegistrar tests) {
        TestArea area = new TestArea(1, 1, 1);
        tests.register("mod_registry_lookup", 5, area, test -> {
            ModRegistry<Spell> found = ModRegistry.find(SPELLS, Spell.class)
                    .orElseThrow(() -> new AssertionError("the registry is found by its id"));
            test.assertTrue(found.isFrozen(), "the owner froze the registry");
            test.assertTrue(found.size() == 2, "two spells: " + found.keys());
            test.assertTrue(found.rawId(GLOW_SPELL) == 1, "raw ids follow registration order");
            test.assertTrue(found.require(SPARK_SPELL).manaCost() == 2, "the spark spell costs 2 mana");
            test.succeed();
        });
        tests.register("config_spec_values", 5, area, test -> {
            test.assertTrue(maxGolems.get() >= 0 && maxGolems.get() <= 20, "the value is inside its range");
            test.assertTrue(!motd.get().isEmpty(), "the text value has a default");
            test.assertTrue(configWarnings.isEmpty(), "the config file needed no correction: " + configWarnings);
            test.succeed();
        });
    }
}
