package com.example.forgeonneoforgenestedmod;

import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge, ADR-0051 60: a Forge mod that nests a Forge mod of its own with Forge's jar-in-jar, as Cherished
 * Worlds nests SpectreLib. MinecraftForge loads the nested jar as a mod; so does the host.
 */
@Mod(ForgeOnNeoForgeNestedMod.MOD_ID)
public final class ForgeOnNeoForgeNestedMod {
    static final String MOD_ID = "forge_on_neoforge_nested_mod";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public ForgeOnNeoForgeNestedMod() {
        LOGGER.info(
                "[{}] constructed; the nested mod is loaded: {}",
                MOD_ID,
                ModList.isLoaded("forge_on_neoforge_nested_child"));
    }
}
