package com.example.compat.loaderuser;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;

/** Needs a running Fabric Loader. */
public final class LoaderUser implements ModInitializer {

    @Override
    public void onInitialize() {
        System.out.println(FabricLoader.getInstance().isModLoaded("fabric-api"));
    }
}
