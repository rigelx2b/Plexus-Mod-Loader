package com.example.forgeonneoforgejarjar;

import com.example.forgeonneoforgejarjar.library.Greeting;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge, ADR-0051 30: a Forge mod that nests a plain library with Forge's jar-in-jar and calls it when
 * constructed. NeoForge's FML loads the nested library from the mod's {@code META-INF/jarjar/metadata.json}.
 */
@Mod(ForgeOnNeoForgeJarJar.MOD_ID)
public final class ForgeOnNeoForgeJarJar {

    static final String MOD_ID = "forge_on_neoforge_jarjar";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public ForgeOnNeoForgeJarJar() {
        LOGGER.info(
                "[{}] constructed; the nested library says: {} (from {})",
                MOD_ID,
                Greeting.text(),
                Greeting.class.getModule().getName());
    }
}
