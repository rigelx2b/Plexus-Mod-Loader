package com.example.compat.loaderuser;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;

/** Asks for the game object, which PolyLoader's FabricLoader does not provide; the link check must block it. */
public final class LoaderUser implements ModInitializer {

    @Override
    @SuppressWarnings("deprecation")
    public void onInitialize() {
        System.out.println(FabricLoader.getInstance().getGameInstance());
    }
}
