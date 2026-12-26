package com.example.forgeonneoforgeconstantunfit;

import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Forge on NeoForge (ADR-0051 26): left out before it is constructed, for its mixin's constant. */
@Mod(ForgeOnNeoForgeConstantUnfit.MOD_ID)
public final class ForgeOnNeoForgeConstantUnfit {

    static final String MOD_ID = "forge_on_neoforge_constant_unfit";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public ForgeOnNeoForgeConstantUnfit() {
        LOGGER.info("[{}] constructed", MOD_ID);
    }
}
