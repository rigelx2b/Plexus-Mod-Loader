package com.example.neoforgeinputdriver;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Drives the Forge test mod {@code forge-on-neoforge-input} in a NeoForge client (Forge on NeoForge, ADR-0051 29): once
 * the player is in the world, it posts NeoForge's screen and input events on NeoForge's game bus with known values, as
 * NeoForge's own hooks would, and logs whether the Forge listener cancelled the key press. It checks how the host passes
 * the events on, not where the game posts them. ADR-0051 52: it also posts NeoForge's name tag events for two entities.
 *
 * <p>Thread: the client thread.
 */
@Mod(NeoForgeInputDriver.MOD_ID)
public final class NeoForgeInputDriver {

    static final String MOD_ID = "neoforge_input_driver";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    private static final int WAIT_TICKS = 40;

    private int ticks;
    private boolean posted;

    public NeoForgeInputDriver() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, this::tick);
    }

    private void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (posted || minecraft.player == null || minecraft.level == null || ++ticks < WAIT_TICKS) {
            return;
        }
        posted = true;
        Screen screen = new Screen(Component.literal("input driver screen")) {};
        NeoForge.EVENT_BUS.post(new ScreenEvent.MouseScrolled.Post(screen, 1.0, 2.0, 0.0, 3.0));
        ScreenEvent.KeyPressed.Pre cancelled =
                NeoForge.EVENT_BUS.post(new ScreenEvent.KeyPressed.Pre(screen, new KeyEvent(65, 30, 0)));
        ScreenEvent.KeyPressed.Pre kept =
                NeoForge.EVENT_BUS.post(new ScreenEvent.KeyPressed.Pre(screen, new KeyEvent(66, 48, 0)));
        NeoForge.EVENT_BUS.post(new InputEvent.MouseButton.Pre(new MouseButtonInfo(1, 0), 1));
        NeoForge.EVENT_BUS.post(new ScreenEvent.Closing(screen));
        MouseButtonEvent button = new MouseButtonEvent(1.0, 2.0, new MouseButtonInfo(2, 0));
        ScreenEvent.MouseButtonPressed.Post pressed =
                NeoForge.EVENT_BUS.post(new ScreenEvent.MouseButtonPressed.Post(screen, button, false, false));
        ScreenEvent.MouseButtonReleased.Post released =
                NeoForge.EVENT_BUS.post(new ScreenEvent.MouseButtonReleased.Post(screen, button, true));
        LOGGER.info(
                "[{}] unhandled press handled after the Forge listener: {}, handled release handled after it: {}",
                MOD_ID,
                pressed.getClickResult(),
                released.getReleaseResult());
        LOGGER.info(
                "[{}] key 65 press cancelled by the Forge listener: {}, key 66 press cancelled: {}",
                MOD_ID,
                cancelled.isCanceled(),
                kept.isCanceled());
        postNameTags();
    }

    /**
     * ADR-0051 52: NeoForge's name tag events as {@code EntityRenderer.submitNameDisplay} posts them, once for the score
     * line and once for the name of an entity with a score, then once for the name of one without; the Forge mod should
     * get one Forge event per entity.
     */
    private static void postNameTags() {
        EntityRenderState scored = new EntityRenderState();
        scored.nameTag = Component.literal("Driver Name");
        scored.scoreText = Component.literal("Driver Score");
        NeoForge.EVENT_BUS.post(nameTag(scored, scored.scoreText));
        NeoForge.EVENT_BUS.post(nameTag(scored, scored.nameTag));
        EntityRenderState plain = new EntityRenderState();
        plain.nameTag = Component.literal("Driver Plain");
        NeoForge.EVENT_BUS.post(nameTag(plain, plain.nameTag));
        LOGGER.info("[{}] name tag events posted for 2 entities", MOD_ID);
    }

    private static RenderNameTagEvent.DoRender nameTag(EntityRenderState state, Component content) {
        return new RenderNameTagEvent.DoRender(state, content, null, new PoseStack(), null, null, 0.0F);
    }
}
