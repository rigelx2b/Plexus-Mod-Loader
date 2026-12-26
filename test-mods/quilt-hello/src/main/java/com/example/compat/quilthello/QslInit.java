package com.example.compat.quilthello;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Declared under QSL's {@code init} key. QSL runs that key and has no release for Minecraft 26.x; because this class is a
 * Fabric initializer, Plexus Mod Loader runs it as Fabric main instead (PLEXUS-COMPAT-311), which the log shows.
 */
public final class QslInit implements ModInitializer {

    private static final Logger LOGGER = LoggerFactory.getLogger("quilt_hello");

    @Override
    public void onInitialize() {
        LOGGER.info("[quilt_hello] QSL init entrypoint ran");
    }
}
