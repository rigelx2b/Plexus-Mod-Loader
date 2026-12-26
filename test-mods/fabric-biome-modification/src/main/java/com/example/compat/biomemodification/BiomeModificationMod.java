package com.example.compat.biomemodification;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import java.lang.reflect.Field;
import java.util.List;
import java.util.function.Supplier;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.biome.v1.ModificationPhase;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

/**
 * Uses Fabric API's biome modifications in mod initialisation: nether wastes get the desert's cactus patches and plains
 * a temperature of 1.25. Once the server has started, it reads them where the game does: the biome's generation
 * settings, the nether generator's features per step (what decorates its chunks; the game test server's overworld is
 * flat), the biome's temperature and what the biome codec sends to clients. Each result is one log line.
 */
public final class BiomeModificationMod implements ModInitializer {

    private static final String PREFIX = "[fabric_biome_modification] ";
    private static final ResourceKey<PlacedFeature> CACTUS =
            ResourceKey.create(Registries.PLACED_FEATURE, Identifier.withDefaultNamespace("patch_cactus_desert"));

    @Override
    public void onInitialize() {
        BiomeModifications.addFeature(
                BiomeSelectors.includeByKey(Biomes.NETHER_WASTES),
                GenerationStep.Decoration.VEGETAL_DECORATION,
                CACTUS);
        BiomeModifications.create(Identifier.fromNamespaceAndPath("fabric_biome_modification", "warm_plains"))
                .add(
                        ModificationPhase.POST_PROCESSING,
                        BiomeSelectors.includeByKey(Biomes.PLAINS),
                        context -> context.getWeather().setTemperature(1.25F));
        ServerLifecycleEvents.SERVER_STARTED.register(BiomeModificationMod::onServerStarted);
    }

    private static void onServerStarted(MinecraftServer server) {
        Biome plains = server.registryAccess().lookupOrThrow(Registries.BIOME).getValueOrThrow(Biomes.PLAINS);
        Biome netherWastes =
                server.registryAccess().lookupOrThrow(Registries.BIOME).getValueOrThrow(Biomes.NETHER_WASTES);
        PlacedFeature cactus =
                server.registryAccess().lookupOrThrow(Registries.PLACED_FEATURE).getValueOrThrow(CACTUS);
        System.out.println(PREFIX + "nether wastes generation settings have minecraft:patch_cactus_desert: "
                + netherWastes.getGenerationSettings().features().stream()
                        .anyMatch(step -> step.stream().anyMatch(holder -> holder.is(CACTUS))));
        ChunkGenerator nether = server.registryAccess()
                .lookupOrThrow(Registries.LEVEL_STEM)
                .getValueOrThrow(LevelStem.NETHER)
                .generator();
        if (nether instanceof FlatLevelSource) {
            // Minecraft 26.3's game test server makes every dimension flat: such a generator places no biome features.
            System.out.println(PREFIX + "the nether generator is flat; it places no biome features");
        } else {
            System.out.println(PREFIX + "nether features per step have minecraft:patch_cactus_desert: "
                    + featuresPerStep(nether).stream()
                            .anyMatch(step -> step.features().contains(cactus)));
        }
        System.out.println(PREFIX + "plains base temperature: " + plains.getBaseTemperature());
        JsonElement sent = Biome.NETWORK_CODEC
                .encodeStart(RegistryOps.create(JsonOps.INSTANCE, server.registryAccess()), plains)
                .getOrThrow();
        System.out.println(PREFIX + "plains temperature sent to clients: "
                + sent.getAsJsonObject().get("temperature").getAsFloat());
    }

    /**
     * The generator's private {@code featuresPerStep}: a memoizing supplier in vanilla, a {@code ClearableLazy} next to
     * MinecraftForge; both are a {@link Supplier}.
     */
    @SuppressWarnings("unchecked")
    private static List<FeatureSorter.StepFeatureData> featuresPerStep(ChunkGenerator generator) {
        try {
            Field field = ChunkGenerator.class.getDeclaredField("featuresPerStep");
            field.setAccessible(true);
            return ((Supplier<List<FeatureSorter.StepFeatureData>>) field.get(generator)).get();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot read ChunkGenerator.featuresPerStep", e);
        }
    }
}
