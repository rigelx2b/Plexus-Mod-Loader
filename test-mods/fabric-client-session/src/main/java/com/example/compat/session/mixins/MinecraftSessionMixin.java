package com.example.compat.session.mixins;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Plays {@value #TICKS} client ticks in the world, then leaves it with "Save and Quit to Title", stays on the title
 * screen for {@value #TITLE_TICKS} ticks (so runs also draw the title screen, where Poly Mod Loader shows the mod counts
 * per loader) and stops the client, so a run with many mods shows the world ticking, saving and closing, not just
 * opening.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftSessionMixin {

    @Unique
    private static final int TICKS = 200;

    @Unique
    private static final int TITLE_TICKS = 40;

    @Unique
    private int session$ticks;

    @Unique
    private boolean session$leaving;

    @Unique
    private int session$titleTicks;

    @Unique
    private boolean session$stopped;

    @Inject(method = "tick", at = @At("TAIL"))
    private void session$tick(CallbackInfo info) {
        Minecraft minecraft = (Minecraft) (Object) this;
        if (!session$leaving) {
            if (minecraft.level != null && minecraft.player != null && ++session$ticks == TICKS) {
                session$leaving = true;
                System.out.println("[fabric_client_session] " + TICKS + " client ticks in the world; save and quit");
                // The pause menu's "Save and Quit to Title": saves the integrated server, then opens the title screen.
                minecraft.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE);
            }
        } else if (!session$stopped && minecraft.level == null && ++session$titleTicks == TITLE_TICKS) {
            session$stopped = true;
            System.out.println("[fabric_client_session] left the saved world; stopping the client");
            minecraft.stop();
        }
    }
}
