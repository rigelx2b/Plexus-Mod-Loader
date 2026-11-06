package com.example.neoforgefml4hello;

import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** A NeoForge mod for FML 4 (NeoForge 20.4, 21.1): FML constructs it, and it says so, so a run shows the mod was loaded. */
@Mod("neoforge_fml4_hello")
public final class NeoForgeFml4Hello {

    private static final Logger LOGGER = LoggerFactory.getLogger("neoforge_fml4_hello");

    /** Called by FML while it constructs its mods. */
    public NeoForgeFml4Hello() {
        LOGGER.info("[neoforge_fml4_hello] constructed by FML");
    }
}
