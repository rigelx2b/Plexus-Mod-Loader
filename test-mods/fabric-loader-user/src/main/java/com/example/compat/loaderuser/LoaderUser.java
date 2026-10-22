package com.example.compat.loaderuser;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.impl.game.GameProvider;

/**
 * Uses Fabric Loader's internal game provider, which PolyLoader does not provide (it provides Fabric Loader's public API
 * and the launcher); the link check must block it. Real mods do this too (veinminer on 26.1).
 */
public final class LoaderUser implements ModInitializer {

    @Override
    public void onInitialize() {
        System.out.println(GameProvider.class.getName());
    }
}
