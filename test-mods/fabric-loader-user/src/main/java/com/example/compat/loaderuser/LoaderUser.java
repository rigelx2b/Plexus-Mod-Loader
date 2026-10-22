package com.example.compat.loaderuser;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.impl.launch.FabricLauncherBase;

/**
 * Uses Fabric Loader's internal launcher class, which PolyLoader does not provide (only Fabric Loader's public API);
 * the link check must block it. Real mods do this too (CustomSkinLoader's bootstrap).
 */
public final class LoaderUser implements ModInitializer {

    @Override
    public void onInitialize() {
        System.out.println(FabricLauncherBase.getLauncher());
    }
}
