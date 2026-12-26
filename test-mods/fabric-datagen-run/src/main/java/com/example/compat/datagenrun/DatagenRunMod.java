package com.example.compat.datagenrun;

import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.datagen.v1.DataGeneratorEntrypoint;
import net.fabricmc.fabric.api.datagen.v1.FabricDataGenerator;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricLanguageProvider;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricTagsProvider;
import net.fabricmc.fabric.api.datagen.v1.provider.SimpleFabricLootTableSubProvider;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;

/**
 * The data generators a mod declares with the {@code fabric-datagen} entrypoint, which Fabric API runs instead of the
 * dedicated server when the JVM has {@code -Dfabric-api.datagen}: an item tag, a chest loot table, an English
 * translation and a shapeless recipe. The build checks the files written to {@code fabric-api.datagen.output-dir}.
 */
public final class DatagenRunMod implements DataGeneratorEntrypoint {

    private static final String MOD_ID = "fabric_datagen_run";

    @Override
    public void onInitializeDataGenerator(FabricDataGenerator generator) {
        System.out.println("[" + MOD_ID + "] onInitializeDataGenerator");
        FabricDataGenerator.Pack pack = generator.createPack();
        pack.addProvider(SampleTags::new);
        pack.addProvider(SampleLoot::new);
        pack.addProvider(SampleLanguage::new);
        pack.addProvider(SampleRecipes::new);
    }

    private static final class SampleTags extends FabricTagsProvider<Item> {

        private static final TagKey<Item> SAMPLE =
                TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(MOD_ID, "sample"));

        SampleTags(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
            super(output, Registries.ITEM, registries);
        }

        @Override
        protected void addTags(HolderLookup.Provider registries) {
            builder(SAMPLE)
                    .add(BuiltInRegistries.ITEM.getResourceKey(Items.STICK).orElseThrow());
        }
    }

    private static final class SampleLoot extends SimpleFabricLootTableSubProvider {

        SampleLoot(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
            super(output, registries, LootContextParamSets.CHEST);
        }

        @Override
        public void generate(java.util.function.BiConsumer<ResourceKey<LootTable>, LootTable.Builder> output) {
            output.accept(
                    ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(MOD_ID, "chests/sample")),
                    LootTable.lootTable().withPool(LootPool.lootPool().add(LootItem.lootTableItem(Items.DIAMOND))));
        }
    }

    private static final class SampleLanguage extends FabricLanguageProvider {

        SampleLanguage(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
            super(output, registries);
        }

        @Override
        public void generateTranslations(HolderLookup.Provider registries, TranslationBuilder translations) {
            translations.add(MOD_ID + ".sample", "Sample");
        }
    }
}
