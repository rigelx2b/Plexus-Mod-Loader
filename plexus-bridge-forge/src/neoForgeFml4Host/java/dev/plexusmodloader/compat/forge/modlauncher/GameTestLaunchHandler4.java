package dev.plexusmodloader.compat.forge.modlauncher;

import net.neoforged.fml.loading.targets.NeoForgeServerLaunchHandler;

/**
 * Mojang's game test server for an installed (production) NeoForge 21.1 / 20.4, as Plexus Mod Loader's launch target {@code
 * game_test_server} (ADR-0039). NeoForge runs game tests only outside production: {@code GameTestHooks.isGametestEnabled()}
 * and {@code isGametestServer()} are false when {@code FMLLoader.isProduction()}. NeoForge's own handlers for that are
 * development ones that look for Minecraft on a development class path. This one is NeoForge's production server handler
 * ({@code forgeserver}: Minecraft and NeoForge from the libraries folder, the patched {@code net.minecraft.server.Main}, which
 * starts the game test server when {@code neoforge.gameTestServer} is set) that reports itself as not production.
 */
public final class GameTestLaunchHandler4 extends NeoForgeServerLaunchHandler {

    /** Called by the service loader. */
    public GameTestLaunchHandler4() {}

    @Override
    public String name() {
        return "plexusmodloader_server_gametest";
    }

    @Override
    public boolean isProduction() {
        return false;
    }
}
