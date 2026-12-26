package com.example.compat.reloadlistener;

import dev.plexusmodloader.api.lifecycle.CommonModInitializer;
import dev.plexusmodloader.api.lifecycle.ModContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads its data files whenever the server loads data packs. It declares no channel, so it also runs next to a NeoForge
 * version that refuses Plexus Mods' payloads ({@code PLEXUS-COMPAT-234}).
 */
public final class NativeReloadListener implements CommonModInitializer {

    private static final Logger LOGGER = LoggerFactory.getLogger("native_reload_listener");

    @Override
    public void onInitializeCommon(ModContext context) {
        context.resources()
                .onDataFiles(
                        "native_reload_listener_notes",
                        ".txt",
                        files -> LOGGER.info("[native_reload_listener] Loaded {} note file(s)", files.size()));
    }
}
