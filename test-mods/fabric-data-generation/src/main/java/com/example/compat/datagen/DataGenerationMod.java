package com.example.compat.datagen;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricTagAppender;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricTagsProvider;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.tags.TagAppender;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * Runs a Fabric API tags provider, as a mod's data generation does, once the server has started: an item tag that
 * replaces others, holds sticks and the planks tag (forced in, as for a tag no installed mod defines) and removes
 * apples. The provider writes into memory instead of files, and the lines name the file it wrote and read the JSON
 * back. Each result is one log line.
 */
public final class DataGenerationMod implements ModInitializer {

    private static final String PREFIX = "[fabric_data_generation] ";
    private static final TagKey<Item> SAMPLE =
            TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("fabric_data_generation", "sample"));

    @Override
    public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(DataGenerationMod::onServerStarted);
    }

    private static void onServerStarted(MinecraftServer server) {
        Path root = Path.of("generated");
        FabricPackOutput output = new FabricPackOutput(
                FabricLoader.getInstance()
                        .getModContainer("fabric_data_generation")
                        .orElseThrow(),
                root,
                false);
        Map<String, String> written = new TreeMap<>();
        CachedOutput cache = (path, bytes, hash) -> written.put(
                root.relativize(path).toString().replace('\\', '/'), new String(bytes, StandardCharsets.UTF_8));
        new SampleTags(output, CompletableFuture.completedFuture(server.registryAccess()))
                .run(cache)
                .join();
        for (Map.Entry<String, String> file : written.entrySet()) {
            System.out.println(PREFIX + "tags provider wrote " + file.getKey());
            JsonObject json = JsonParser.parseString(file.getValue()).getAsJsonObject();
            System.out.println(PREFIX + "replace: " + json.get("replace"));
            System.out.println(PREFIX + "values: " + json.get("values"));
            // Fabric API writes removals to "fabric:remove", NeoForge to its own field: only whether apples are listed
            // outside the values is compared.
            boolean removed = file.getValue().contains("\"minecraft:apple\"")
                    && !json.get("values").toString().contains("minecraft:apple");
            System.out.println(PREFIX + "minecraft:apple is listed for removal: " + removed);
        }
    }

    private static final class SampleTags extends FabricTagsProvider<Item> {

        SampleTags(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
            super(output, Registries.ITEM, registries);
        }

        @Override
        @SuppressWarnings("unchecked")
        protected void addTags(HolderLookup.Provider registries) {
            TagAppender<Item> appender = builder(SAMPLE);
            appender.add(BuiltInRegistries.ITEM.getResourceKey(Items.STICK).orElseThrow());
            FabricTagAppender<Item> fabric = (FabricTagAppender<Item>) appender;
            fabric.setReplace(true);
            fabric.forceAddTag(ItemTags.PLANKS);
            fabric.remove(BuiltInRegistries.ITEM.getResourceKey(Items.APPLE).orElseThrow());
        }
    }
}
