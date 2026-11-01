package com.example.compat.customfluid;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.material.Fluid;

/**
 * With {@code -Dfabric_custom_fluid.clientProbe=true}: once the player is in a world, puts them in survival mode at the
 * bottom of the sludge pool the server built, keeps them sprinting there, and after 40 ticks names what the client sees
 * (eyes in the sludge, air below full, swimming) and saves {@code screenshots/fluid.png}, where the air bubbles show.
 * The client side of fabric-content-registries-v0's fluid behaviour: its LocalPlayer and Hud mixins.
 */
public final class CustomFluidClient implements ClientModInitializer {

    private static final String PREFIX = "[fabric_custom_fluid] ";
    private static final boolean PROBE = Boolean.getBoolean("fabric_custom_fluid.clientProbe");
    private static final TagKey<Fluid> SLUDGE_TAG =
            TagKey.create(Registries.FLUID, Identifier.fromNamespaceAndPath(CustomFluidMod.NAMESPACE, "sludge"));
    private static final int START = 20;
    private static final int CHECK = START + 40;

    private int ticks;

    @Override
    public void onInitializeClient() {
        if (PROBE) {
            ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        }
    }

    private void tick(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (player == null || server == null || ticks > CHECK) {
            return;
        }
        ticks++;
        if (ticks == START) {
            int[] pool = CustomFluidMod.drowningPool();
            command(server, "gamemode survival @a");
            command(server, "tp @a " + (pool[0] + 0.5) + " " + pool[1] + " " + (pool[2] + 0.5) + " 0 0");
            System.out.println(PREFIX + "client probe: player put in the sludge pool");
        }
        if (ticks > START) {
            // As a player holding the sprint key under the surface.
            player.setSprinting(true);
        }
        if (ticks == CHECK) {
            System.out.println(PREFIX + "client player eyes in sludge: " + player.isEyeInFluid(SLUDGE_TAG));
            System.out.println(
                    PREFIX + "client player air below full: " + (player.getAirSupply() < player.getMaxAirSupply()));
            System.out.println(PREFIX + "client player swims in sludge while sprinting: " + player.isSwimming());
            Screenshot.grab(minecraft.gameDirectory, "fluid.png", renderTarget(minecraft), 1, message -> {});
            System.out.println(PREFIX + "screenshot fluid.png");
        }
    }

    private static void command(IntegratedServer server, String command) {
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }

    /** The client's main render target: a method of Minecraft on 26.2, of its game renderer on 26.3. */
    private static RenderTarget renderTarget(Minecraft minecraft) {
        try {
            return (RenderTarget)
                    Minecraft.class.getMethod("getMainRenderTarget").invoke(minecraft);
        } catch (NoSuchMethodException e) {
            try {
                return (RenderTarget) minecraft
                        .gameRenderer
                        .getClass()
                        .getMethod("mainRenderTarget")
                        .invoke(minecraft.gameRenderer);
            } catch (ReflectiveOperationException inner) {
                throw new IllegalStateException("no main render target on this Minecraft version", inner);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot read the main render target", e);
        }
    }
}
