package com.example.forgeonneoforgeenvironment;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.FMLPaths;

/**
 * Forge on NeoForge: a Forge mod that reads where it runs as Forge mods do, through Forge's {@code FMLEnvironment.dist},
 * {@code FMLLoader.getDist()} and {@code FMLLoader.getGamePath()}; its mixin ({@code BootstrapMixin}) reads the side
 * when the game bootstraps. On each side it loads a class whose method is marked with Forge's {@code @OnlyIn} for that
 * side, which Forge's dist cleaner keeps (ADR-0051 37); Forge 26 refuses a mod class with a member marked for the other
 * side, so the class for the other side is never loaded.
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
        Class<?> side = dist != null && dist.isDedicatedServer() ? ServerSide.class : ClientSide.class;
        System.out.println("[" + MOD_ID + "] @OnlyIn(" + dist + ") method kept: "
                + Arrays.stream(side.getDeclaredMethods())
                        .anyMatch(method -> method.getName().equals("only")));
    }

    /** Loaded only on a dedicated or game test server. */
    static final class ServerSide {
        @OnlyIn(Dist.DEDICATED_SERVER)
        static String only() {
            return "server";
        }
    }

    /** Loaded only on a client. */
    static final class ClientSide {
        @OnlyIn(Dist.CLIENT)
        static String only() {
            return "client";
        }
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
