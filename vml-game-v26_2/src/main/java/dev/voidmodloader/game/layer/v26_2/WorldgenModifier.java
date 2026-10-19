package dev.voidmodloader.game.layer.v26_2;

import dev.voidmodloader.api.worldgen.BiomeSelector;
import dev.voidmodloader.game.version.layer.NativeDeclarations.FeatureDeclaration;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Attaches mod placed features to biomes when a server creates its levels, before any chunk
 * generator collects the features per step. The game keeps the feature lists in a private final
 * field of {@link BiomeGenerationSettings}; this replaces that list on the server's own biome
 * objects, which are created fresh for every server.
 */
final class WorldgenModifier {

    private static final Logger LOGGER = LoggerFactory.getLogger("VML");

    private WorldgenModifier() {}

    static void apply(RegistryAccess registries, List<FeatureDeclaration> features) {
        if (features.isEmpty()) {
            return;
        }
        Registry<Biome> biomes = registries.lookupOrThrow(Registries.BIOME);
        Registry<PlacedFeature> placed = registries.lookupOrThrow(Registries.PLACED_FEATURE);
        Field featuresField;
        try {
            featuresField = BiomeGenerationSettings.class.getDeclaredField("features");
            featuresField.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("VML-WORLDGEN-003 cannot reach biome feature lists", e);
        }
        int changedBiomes = 0;
        for (Holder.Reference<Biome> biome : biomes.listElements().toList()) {
            List<HolderSet<PlacedFeature>> steps = null;
            for (FeatureDeclaration feature : features) {
                if (!matches(biome, feature.biomes())) {
                    continue;
                }
                Holder<PlacedFeature> holder = placed.get(
                                ResourceKey.create(Registries.PLACED_FEATURE, Views.id(feature.placedFeature())))
                        .orElseThrow(() -> new IllegalStateException("VML-WORLDGEN-001 mod " + feature.ownerModId()
                                + " adds unknown placed feature " + feature.placedFeature()));
                if (steps == null) {
                    steps = new ArrayList<>(
                            biome.value().getGenerationSettings().features());
                }
                int step =
                        GenerationStep.Decoration.valueOf(feature.step().name()).ordinal();
                while (steps.size() <= step) {
                    steps.add(HolderSet.direct(List.of()));
                }
                List<Holder<PlacedFeature>> inStep =
                        new ArrayList<>(steps.get(step).stream().toList());
                if (!inStep.contains(holder)) {
                    inStep.add(holder);
                }
                steps.set(step, HolderSet.direct(inStep));
            }
            if (steps != null) {
                try {
                    featuresField.set(biome.value().getGenerationSettings(), List.copyOf(steps));
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException("VML-WORLDGEN-003 cannot change biome features", e);
                }
                changedBiomes++;
            }
        }
        LOGGER.info("[VML] Added {} feature(s) to {} biome(s)", features.size(), changedBiomes);
    }

    private static boolean matches(Holder.Reference<Biome> biome, BiomeSelector selector) {
        return switch (selector) {
            case BiomeSelector.ById byId ->
                byId.ids().contains(Views.id(biome.key().identifier()));
            case BiomeSelector.ByTag byTag -> biome.is(TagKey.create(Registries.BIOME, Views.id(byTag.tag())));
        };
    }
}
