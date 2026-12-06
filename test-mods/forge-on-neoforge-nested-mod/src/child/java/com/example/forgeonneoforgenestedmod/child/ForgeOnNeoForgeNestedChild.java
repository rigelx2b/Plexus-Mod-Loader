package com.example.forgeonneoforgenestedmod.child;

import net.minecraft.resources.Identifier;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLConfig;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.SimpleChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge, ADR-0051 60: the Forge mod nested in {@code forge_on_neoforge_nested_mod}. Constructed, it reads
 * Forge's folder of default config files and builds a channel with each side's version test, as SpectreLib does.
 */
@Mod(ForgeOnNeoForgeNestedChild.MOD_ID)
public final class ForgeOnNeoForgeNestedChild {
    static final String MOD_ID = "forge_on_neoforge_nested_child";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public ForgeOnNeoForgeNestedChild() {
        SimpleChannel channel = ChannelBuilder.named(Identifier.fromNamespaceAndPath(MOD_ID, "main"))
                .networkProtocolVersion(1)
                .clientAcceptedVersions((status, version) -> true)
                .serverAcceptedVersions((status, version) -> true)
                .simpleChannel();
        LOGGER.info(
                "[{}] constructed; default config folder: {}; channel built: {}",
                MOD_ID,
                FMLConfig.defaultConfigPath(),
                channel != null);
    }
}
