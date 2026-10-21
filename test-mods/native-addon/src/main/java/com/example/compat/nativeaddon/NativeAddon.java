package com.example.compat.nativeaddon;

import com.example.compat.fabriclib.FabricLib;
import dev.polyloader.api.lifecycle.CommonModInitializer;
import dev.polyloader.api.lifecycle.ModContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Reads the Fabric library; the value proves the Fabric mod ran first. */
public final class NativeAddon implements CommonModInitializer {

    private static final Logger LOGGER = LoggerFactory.getLogger("native_addon");

    @Override
    public void onInitializeCommon(ModContext context) {
        LOGGER.info("[native_addon] fabric_lib says {}", FabricLib.greeting());
    }
}
