package dev.plexusmodloader.compat.forge.adapter;

import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.ModifiableBiomeInfo;

/**
 * A Forge mod's biome modifier on NeoForge (ADR-0051 169). The host renames Forge's {@code BiomeModifier}, its {@code
 * Phase} and the builders to NeoForge's in a Forge mod's classes, and a class that implemented Forge's implements this
 * interface in its place. NeoForge up to 26.2 declares the same {@code modify} as Forge; NeoForge 26.3 passes the
 * registries first, which the second method drops. It has no {@code @Override}, as this is compiled against 26.2.
 *
 * <p>Thread: the server thread, as the server starts.
 */
public interface ForgeBiomeModifier extends BiomeModifier {

    /** Forge's method, which the mod's class implements. */
    @Override
    void modify(Holder<Biome> biome, Phase phase, ModifiableBiomeInfo.BiomeInfo.Builder builder);

    /** NeoForge 26.3's method. */
    default void modify(
            RegistryAccess registries,
            Holder<Biome> biome,
            Phase phase,
            ModifiableBiomeInfo.BiomeInfo.Builder builder) {
        modify(biome, phase, builder);
    }
}
