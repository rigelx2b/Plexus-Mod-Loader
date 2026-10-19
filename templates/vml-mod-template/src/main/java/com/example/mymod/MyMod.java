package com.example.mymod;

import dev.voidmodloader.api.event.server.ServerEvents;
import dev.voidmodloader.api.lifecycle.CommonModInitializer;
import dev.voidmodloader.api.lifecycle.ModContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Entry point of the mod; listed under entrypoints.common in void.mod.json. */
public final class MyMod implements CommonModInitializer {

    private static final Logger LOGGER = LoggerFactory.getLogger("my_mod");

    @Override
    public void onInitializeCommon(ModContext context) {
        LOGGER.info("[{}] Hello from {} {}", context.modId(), context.modId(), context.modVersion());
        context.events()
                .register(
                        ServerEvents.STARTED,
                        server -> LOGGER.info("[{}] Server started at tick {}", context.modId(), server.tickCount()));
    }
}
