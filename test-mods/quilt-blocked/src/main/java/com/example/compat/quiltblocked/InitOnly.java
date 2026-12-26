package com.example.compat.quiltblocked;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Declared under QSL's {@code init} key only. QSL has no release for Minecraft 26.x; because this class is a Fabric
 * initializer, Plexus Mod Loader runs it as Fabric main instead (PLEXUS-COMPAT-311), which the log shows.
 */
public final class InitOnly implements ModInitializer {

    private static final Logger LOGGER = LoggerFactory.getLogger("quilt_init_only");

    @Override
    public void onInitialize() {
        LOGGER.info("[quilt_init_only] QSL init entrypoint ran");
    }
}
