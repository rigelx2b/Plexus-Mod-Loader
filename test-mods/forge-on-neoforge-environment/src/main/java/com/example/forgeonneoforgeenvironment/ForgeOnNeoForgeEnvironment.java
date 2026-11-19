package com.example.forgeonneoforgeenvironment;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.FMLPaths;

/**
 * Forge on NeoForge: a Forge mod that reads where it runs as Forge mods do, through Forge's {@code FMLEnvironment.dist},
 * {@code FMLLoader.getDist()} and {@code FMLLoader.getGamePath()}; its mixin ({@code BootstrapMixin}) reads the side
 * when the game bootstraps.
 */
@Mod(ForgeOnNeoForgeEnvironment.MOD_ID)
public final class ForgeOnNeoForgeEnvironment {

    static final String MOD_ID = "forge_on_neoforge_environment";

    public ForgeOnNeoForgeEnvironment() {
        Dist dist = FMLEnvironment.dist;
        System.out.println("[" + MOD_ID + "] constructed: FMLEnvironment.dist = " + dist + ", FMLLoader.getDist() = "
                + FMLLoader.getDist() + ", isDedicatedServer() = " + (dist != null && dist.isDedicatedServer()));
        Path gamePath = FMLLoader.getGamePath();
        System.out.println("[" + MOD_ID + "] FMLLoader.getGamePath() is FMLPaths.GAMEDIR: "
                + (gamePath != null && sameFile(gamePath, FMLPaths.GAMEDIR.get())));
    }

    /** Called from the game's {@code Bootstrap.bootStrap} by {@code BootstrapMixin}. */
    public static void bootStrap() {
        System.out.println("[" + MOD_ID + "] Bootstrap.bootStrap: FMLEnvironment.dist = " + FMLEnvironment.dist);
    }

    private static boolean sameFile(Path one, Path other) {
        try {
            return Files.isSameFile(one, other);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
