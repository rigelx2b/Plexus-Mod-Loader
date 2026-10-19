package com.example.vml.minimal;

import dev.voidmodloader.api.lifecycle.CommonModInitializer;
import dev.voidmodloader.api.lifecycle.ModContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Common entrypoint of the smallest possible VML Native mod: it only proves it was called. */
public final class MinimalNativeMod implements CommonModInitializer {

    private static final Logger LOGGER = LoggerFactory.getLogger("minimal_native_mod");

    @Override
    public void onInitializeCommon(ModContext context) {
        LOGGER.info(
                "[{}] Hello from {} {} on {}", context.modId(), context.modId(), context.modVersion(), context.side());
        context.onShutdown("say goodbye", () -> LOGGER.info("[{}] Shutdown task ran", context.modId()));
    }
}
