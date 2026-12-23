package dev.plexusmodloader.compat.forge.adapter;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraftforge.registries.DeferredRegister;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.BiomeSpecialEffectsBuilder;
import net.neoforged.neoforge.common.world.ClimateSettingsBuilder;
import net.neoforged.neoforge.common.world.ModifiableBiomeInfo;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Forge's biome and loot modifier registries as NeoForge's, and the biome builder's getters whose name or type differs
 * (ADR-0051 169; {@code ForgeMemberCalls} in the bridge API). A Forge mod registers its codecs in NeoForge's registries,
 * and NeoForge reads and applies the modifiers ({@link ForgeBiomeModifier}, {@link ForgeGlobalLootModifier}).
 *
 * <p>Thread: any; the holder is made once.
 */
public final class DataModifiersAdapter implements ForgeAdapter {

    /** Made on first use, after NeoForge's registries. */
    private static final class LootSerializers {
        private static final DeferredRegister.RegistryHolder<MapCodec<? extends IGlobalLootModifier>> HOLDER =
                ForgeRegistryHolders.of(NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS);
    }

    @Override
    public void install(AdapterHost host) {
        // Nothing to listen to: the reads and calls come here.
    }

    /** In place of Forge's {@code ForgeRegistries.GLOBAL_LOOT_MODIFIER_SERIALIZERS}. */
    public static DeferredRegister.RegistryHolder<MapCodec<? extends IGlobalLootModifier>> lootModifierSerializers() {
        return LootSerializers.HOLDER;
    }

    /** In place of Forge's {@code ForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS}. */
    public static ResourceKey<Registry<MapCodec<? extends IGlobalLootModifier>>> lootModifierSerializersKey() {
        return NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS;
    }

    /** In place of Forge's {@code ForgeRegistries.Keys.BIOME_MODIFIER_SERIALIZERS}. */
    public static ResourceKey<Registry<MapCodec<? extends BiomeModifier>>> biomeModifierSerializersKey() {
        return NeoForgeRegistries.Keys.BIOME_MODIFIER_SERIALIZERS;
    }

    /** Forge 26.3's name; NeoForge's builder extends the vanilla one Forge returns. */
    public static BiomeGenerationSettings.PlainBuilder generationSettings(
            ModifiableBiomeInfo.BiomeInfo.Builder builder) {
        return builder.getGenerationSettings();
    }

    /** Forge's name up to 26.2. */
    public static BiomeGenerationSettings.PlainBuilder getGenerationSettings(
            ModifiableBiomeInfo.BiomeInfo.Builder builder) {
        return builder.getGenerationSettings();
    }

    /** Forge 26.3's name. */
    public static ClimateSettingsBuilder climateSettings(ModifiableBiomeInfo.BiomeInfo.Builder builder) {
        return builder.getClimateSettings();
    }

    /** Forge 26.3's name. */
    public static BiomeSpecialEffectsBuilder effects(ModifiableBiomeInfo.BiomeInfo.Builder builder) {
        return builder.getSpecialEffects();
    }
}
