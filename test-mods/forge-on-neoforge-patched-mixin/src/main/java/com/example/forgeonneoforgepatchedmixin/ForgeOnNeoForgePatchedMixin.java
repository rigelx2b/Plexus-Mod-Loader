package com.example.forgeonneoforgepatchedmixin;

import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge: a Forge mod whose mixin injects into {@code Entity.canUpdate()}, which only MinecraftForge's
 * patches add. The link check's Mixin check leaves it out on NeoForge before it runs, so it is never constructed there.
 */
@Mod(ForgeOnNeoForgePatchedMixin.MOD_ID)
public final class ForgeOnNeoForgePatchedMixin {

    static final String MOD_ID = "forge_on_neoforge_patched_mixin";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public ForgeOnNeoForgePatchedMixin() {
        LOGGER.info("[{}] constructed", MOD_ID);
    }
}
