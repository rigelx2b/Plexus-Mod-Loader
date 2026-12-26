package com.example.plexussession;

import dev.plexusmodloader.api.client.ClientEvents;
import dev.plexusmodloader.api.lifecycle.ClientModInitializer;
import dev.plexusmodloader.api.lifecycle.ModContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Test mod: drives a client window with the Native API only, so it runs next to any host loader on every version.
public final class PlexusClientSession implements ClientModInitializer {

    private static final Logger LOGGER = LoggerFactory.getLogger("plexus_client_session");
    private static final int TICKS = 200;

    private int ticks;
    private boolean leaving;

    @Override
    public void onInitializeClient(ModContext context) {
        String id = context.modId();
        context.events().register(ClientEvents.TICK, view -> {
            if (!leaving && view.player().isPresent() && ++ticks == TICKS) {
                leaving = true;
                LOGGER.info("[{}] {} client ticks in the world; save and quit", id, TICKS);
                view.leaveWorld();
            }
        });
        context.events().register(ClientEvents.LEFT_WORLD, view -> LOGGER.info("[{}] Client left the world", id));
        LOGGER.info("[{}] waiting for the world", id);
    }
}
