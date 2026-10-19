package dev.voidmodloader.game.layer.v26_2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.google.gson.JsonObject;
import dev.voidmodloader.api.content.entity.MobCategory;
import dev.voidmodloader.api.resource.ResourceId;
import dev.voidmodloader.api.worldgen.BiomeDefinition;
import dev.voidmodloader.api.worldgen.GenerationStepName;
import org.junit.jupiter.api.Test;

class GeneratedDataPackTest {

    @Test
    void codeBiomesUseTheGameBiomeFileFormat() {
        JsonObject json = GeneratedDataPack.biomeJson(BiomeDefinition.builder()
                .climate(0.5f, 0.25f, false)
                .skyColor(0x123456)
                .grassColor(0x00ff00)
                .feature(GenerationStepName.VEGETAL_DECORATION, ResourceId.minecraft("flower_plains"))
                .spawn(MobCategory.CREATURE, ResourceId.minecraft("sheep"), 8, 2, 4)
                .build());

        assertEquals(
                "#123456",
                json.getAsJsonObject("attributes")
                        .get("minecraft:visual/sky_color")
                        .getAsString());
        assertEquals(
                "#00ff00", json.getAsJsonObject("effects").get("grass_color").getAsString());
        assertFalse(json.getAsJsonObject("effects").has("foliage_color"), "unset colours are left out");
        assertEquals(11, json.getAsJsonArray("features").size(), "one list per generation step");
        assertEquals(
                "minecraft:flower_plains",
                json.getAsJsonArray("features").get(9).getAsJsonArray().get(0).getAsString(),
                "vegetal decoration is step 9");
        JsonObject sheep = json.getAsJsonObject("spawners")
                .getAsJsonArray("creature")
                .get(0)
                .getAsJsonObject();
        assertEquals("minecraft:sheep", sheep.get("type").getAsString());
        assertEquals(4, sheep.get("maxCount").getAsInt());
        assertEquals(8, json.getAsJsonObject("spawners").size(), "every spawn group is present");
        assertFalse(json.get("has_precipitation").getAsBoolean());
        assertEquals(0.5f, json.get("temperature").getAsFloat());
    }
}
