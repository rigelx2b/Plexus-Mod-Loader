package com.example.forgeonneoforgecapabilities;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraftforge.common.world.BiomeModifier;
import net.minecraftforge.common.world.ModifiableBiomeInfo;

/** A Forge biome modifier that makes the plains as warm as {@link #TEMPERATURE}. */
record Warm() implements BiomeModifier {

    static final float TEMPERATURE = 1.75f;
    static final MapCodec<Warm> CODEC = MapCodec.unit(new Warm());

    @Override
    public void modify(Holder<Biome> biome, Phase phase, ModifiableBiomeInfo.BiomeInfo.Builder builder) {
        if (phase == Phase.MODIFY && biome.is(Biomes.PLAINS)) {
            builder.getClimateSettings().setTemperature(TEMPERATURE);
        }
    }

    @Override
    public MapCodec<? extends BiomeModifier> codec() {
        return CODEC;
    }
}
