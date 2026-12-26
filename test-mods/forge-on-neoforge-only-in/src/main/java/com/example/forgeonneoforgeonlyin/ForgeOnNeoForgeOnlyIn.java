package com.example.forgeonneoforgeonlyin;

import java.util.Arrays;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.common.Mod;

/**
 * Forge on NeoForge (ADR-0051 45): a Forge mod that, on a server, loads a class with a method marked {@code
 * @OnlyIn(Dist.CLIENT)}, as Simple Voice Chat loads its {@code ForgeNetManager}, and logs whether the method is still
 * there. On a player's MinecraftForge ({@code forgeOnlyIn}) Forge's dist cleaner does not take a mod's classes, so the
 * method stays; Forge on NeoForge ({@code forgeOnNeoForgeOnlyIn}) must log the same.
 */
@Mod(ForgeOnNeoForgeOnlyIn.MOD_ID)
public final class ForgeOnNeoForgeOnlyIn {

    static final String MOD_ID = "forge_on_neoforge_only_in";

    public ForgeOnNeoForgeOnlyIn() {
        boolean kept = Arrays.stream(Networking.class.getDeclaredMethods())
                .anyMatch(method -> method.getName().equals("sendFromClient"));
        System.out.println("[" + MOD_ID + "] on a server, a loaded class keeps its @OnlyIn(CLIENT) method: " + kept);
    }

    /** As a mod's network manager: one method for the client only, the rest for both sides. */
    static final class Networking {

        static void sendFromServer() {}

        @OnlyIn(Dist.CLIENT)
        static void sendFromClient() {}
    }
}
