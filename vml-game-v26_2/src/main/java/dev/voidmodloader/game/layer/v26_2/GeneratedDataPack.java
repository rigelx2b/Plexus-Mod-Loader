package dev.voidmodloader.game.layer.v26_2;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.voidmodloader.api.content.entity.MobCategory;
import dev.voidmodloader.api.devtools.gametest.TestArea;
import dev.voidmodloader.api.resource.ResourceId;
import dev.voidmodloader.api.worldgen.BiomeDefinition;
import dev.voidmodloader.api.worldgen.BiomeSpawn;
import dev.voidmodloader.api.worldgen.GenerationStepName;
import dev.voidmodloader.game.version.layer.NativeDeclarations;
import dev.voidmodloader.game.version.layer.NativeDeclarations.BiomeDeclaration;
import dev.voidmodloader.game.version.layer.NativeDeclarations.GameTestDeclaration;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.levelgen.GenerationStep;

/**
 * Writes the data VML derives from declarations: one {@code test_instance} per registered game test,
 * in the format of the game's own {@code minecraft:always_pass}, and one biome file per biome
 * defined in code. The directory is recreated on every start under the game directory
 * ({@code .vml/generated-pack}), so it can be inspected.
 */
final class GeneratedDataPack {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final List<String> SPAWN_GROUPS = List.of(
            "ambient",
            "axolotls",
            "creature",
            "misc",
            "monster",
            "underground_water_creature",
            "water_ambient",
            "water_creature");

    private GeneratedDataPack() {}

    /**
     * The written pack.
     *
     * @param root pack directory
     * @param version changes whenever any generated file changes, so clients and servers with
     *     different content do not treat it as the same known pack
     */
    record Written(Path root, String version) {}

    static Optional<Written> write(NativeDeclarations declarations) throws IOException {
        Path root = Path.of(".vml", "generated-pack").toAbsolutePath();
        deleteRecursively(root);
        List<GameTestDeclaration> tests = declarations.gameTests();
        List<BiomeDeclaration> biomes = declarations.biomes();
        if (tests.isEmpty() && biomes.isEmpty()) {
            return Optional.empty();
        }
        int hash = 1;
        for (GameTestDeclaration test : tests) {
            String json = """
                    {
                      "type": "minecraft:function",
                      "environment": "minecraft:default",
                      "function": "%s",
                      "max_ticks": %d,
                      "required": true,
                      "setup_ticks": 1,
                      "structure": "%s"
                    }
                    """.formatted(test.id(), test.maxTicks(), structure(root, test.area()));
            hash = 31 * hash + writeFile(root, test.id(), "test_instance", json);
        }
        for (BiomeDeclaration biome : biomes) {
            hash = 31 * hash
                    + writeFile(root, biome.id(), "worldgen/biome", GSON.toJson(biomeJson(biome.definition())));
        }
        return Optional.of(new Written(root, Integer.toHexString(hash)));
    }

    /** The empty structure of a test area: the game's own for one block, else one VML writes. */
    private static String structure(Path root, TestArea area) throws IOException {
        if (area.equals(TestArea.SINGLE_BLOCK)) {
            return "minecraft:empty";
        }
        String name = "empty_" + area.width() + "x" + area.height() + "x" + area.depth();
        Path file = root.resolve("data").resolve("vml").resolve("structure").resolve(name + ".nbt");
        if (!Files.exists(file)) {
            Files.createDirectories(file.getParent());
            CompoundTag structure = new CompoundTag();
            ListTag size = new ListTag();
            size.add(IntTag.valueOf(area.width()));
            size.add(IntTag.valueOf(area.height()));
            size.add(IntTag.valueOf(area.depth()));
            structure.put("size", size);
            structure.put("blocks", new ListTag());
            structure.put("palette", new ListTag());
            structure.put("entities", new ListTag());
            // VML starts the game layer before the game reads its version file.
            SharedConstants.tryDetectVersion();
            structure.putInt(
                    "DataVersion",
                    SharedConstants.getCurrentVersion().dataVersion().version());
            NbtIo.writeCompressed(structure, file);
        }
        return "vml:" + name;
    }

    private static int writeFile(Path root, ResourceId id, String directory, String json) throws IOException {
        Path file =
                root.resolve("data").resolve(id.namespace()).resolve(directory).resolve(id.path() + ".json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, json, StandardCharsets.UTF_8);
        return (file.getFileName() + json).hashCode();
    }

    /** The game's biome file format, as in {@code data/minecraft/worldgen/biome/plains.json}. */
    static JsonObject biomeJson(BiomeDefinition definition) {
        JsonObject json = new JsonObject();
        JsonObject attributes = new JsonObject();
        attributes.addProperty("minecraft:visual/sky_color", color(definition.skyColor()));
        definition.fogColor().ifPresent(color -> attributes.addProperty("minecraft:visual/fog_color", color(color)));
        json.add("attributes", attributes);
        json.add("carvers", new JsonArray());
        json.addProperty("downfall", definition.downfall());
        JsonObject effects = new JsonObject();
        effects.addProperty("water_color", color(definition.waterColor()));
        definition.grassColor().ifPresent(color -> effects.addProperty("grass_color", color(color)));
        definition.foliageColor().ifPresent(color -> effects.addProperty("foliage_color", color(color)));
        json.add("effects", effects);
        JsonArray features = new JsonArray();
        for (int step = 0; step < GenerationStep.Decoration.values().length; step++) {
            features.add(new JsonArray());
        }
        definition.features().forEach((step, ids) -> {
            JsonArray inStep = features.get(stepIndex(step)).getAsJsonArray();
            ids.forEach(id -> inStep.add(id.toString()));
        });
        json.add("features", features);
        json.addProperty("has_precipitation", definition.precipitation());
        json.add("spawn_costs", new JsonObject());
        JsonObject spawners = new JsonObject();
        SPAWN_GROUPS.forEach(group -> spawners.add(group, new JsonArray()));
        for (BiomeSpawn spawn : definition.spawns()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("type", spawn.type().toString());
            entry.addProperty("maxCount", spawn.maxGroup());
            entry.addProperty("minCount", spawn.minGroup());
            entry.addProperty("weight", spawn.weight());
            spawners.getAsJsonArray(group(spawn.category())).add(entry);
        }
        json.add("spawners", spawners);
        json.addProperty("temperature", definition.temperature());
        return json;
    }

    private static int stepIndex(GenerationStepName step) {
        return GenerationStep.Decoration.valueOf(step.name()).ordinal();
    }

    private static String group(MobCategory category) {
        return category.name().toLowerCase(Locale.ROOT);
    }

    private static String color(int rgb) {
        return String.format(Locale.ROOT, "#%06x", rgb & 0xFFFFFF);
    }

    private static void deleteRecursively(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }
}
