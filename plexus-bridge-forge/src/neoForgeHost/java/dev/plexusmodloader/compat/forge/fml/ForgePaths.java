package dev.plexusmodloader.compat.forge.fml;

import java.nio.file.Path;

/**
 * Forge on NeoForge (ADR-0051): Forge's paths ({@code net.minecraftforge.fml.loading.FMLPaths}, in Forge's {@code
 * fmlloader} jar among the loader libraries) for the game NeoForge runs. MinecraftForge's loader sets them from its
 * launch environment before any mixin runs; here Forge's own {@code FMLPaths.loadAbsolutePaths} sets them to the game
 * directory NeoForge gets, so that a Forge mod's {@code FMLPaths.CONFIGDIR.get()} is the same {@code config} folder
 * NeoForge's mods use.
 *
 * <p>Set with Forge's side ({@link ForgeEnvironment}), before FML starts: a mixin into the game's {@code main} reads them
 * before any mod is constructed (Euphoria Patcher 1.10.5, {@code NullPointerException} in a 26.2 client window,
 * 2026-12-18).
 *
 * <p>Thread: the launching thread; set once.
 */
final class ForgePaths {

    private static boolean set;

    private ForgePaths() {}

    /** Sets Forge's paths to {@code gameDirectory} and the folders in it, once; creates the folders, as Forge does. */
    static synchronized void setTo(Path gameDirectory) {
        if (set) {
            return;
        }
        net.minecraftforge.fml.loading.FMLPaths.loadAbsolutePaths(gameDirectory);
        set = true;
    }
}
