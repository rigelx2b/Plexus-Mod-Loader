package com.example.compat.quiltadapteruser;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Has no public constructor: only the quilt_test adapter, through create(), can make it. */
public final class QuiltAdapterUser implements ModInitializer {

    private static final Logger LOGGER = LoggerFactory.getLogger("quilt_adapter_user");

    private QuiltAdapterUser() {}

    public static QuiltAdapterUser create() {
        return new QuiltAdapterUser();
    }

    @Override
    public void onInitialize() {
        LOGGER.info("[quilt_adapter_user] created by the quilt_test language adapter");
    }
}
