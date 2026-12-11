package com.example.forgeonneoforgeinput;

import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.util.Result;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge, ADR-0051 29, client only: listens to Forge's screen and input events, which the host passes on from
 * NeoForge's, and logs what each one carries. The key press listener cancels the press of key 65, so that the NeoForge
 * driver ({@code neoforge-input-driver}) can see the cancellation come back to NeoForge's event; the mouse button
 * {@code Post} listeners set {@code ALLOW} on a press and {@code DENY} on a release (ADR-0051 31).
 */
@Mod(ForgeOnNeoForgeInput.MOD_ID)
public final class ForgeOnNeoForgeInput {

    static final String MOD_ID = "forge_on_neoforge_input";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    /** The key whose press the listener cancels. */
    private static final int CANCELLED_KEY = 65;

    public ForgeOnNeoForgeInput() {
        ScreenEvent.MouseScrolled.Post.BUS.addListener(event -> LOGGER.info(
                "[{}] ScreenEvent.MouseScrolled.Post at {},{} by {}",
                MOD_ID,
                event.getMouseX(),
                event.getMouseY(),
                event.getDeltaY()));
        ScreenEvent.KeyPressed.Pre.BUS.addListener(event -> {
            LOGGER.info("[{}] ScreenEvent.KeyPressed.Pre for key {}", MOD_ID, event.getKeyCode());
            return event.getKeyCode() == CANCELLED_KEY;
        });
        ScreenEvent.Closing.BUS.addListener(event -> LOGGER.info(
                "[{}] ScreenEvent.Closing for {}",
                MOD_ID,
                event.getScreen().getTitle().getString()));
        InputEvent.MouseButton.Pre.BUS.addListener(event -> {
            LOGGER.info(
                    "[{}] InputEvent.MouseButton.Pre for button {}, action {}",
                    MOD_ID,
                    event.getButton(),
                    event.getAction());
            return false;
        });
        // ADR-0051 31: a result set here is written back to NeoForge's event.
        ScreenEvent.MouseButtonPressed.Post.BUS.addListener(event -> {
            LOGGER.info(
                    "[{}] ScreenEvent.MouseButtonPressed.Post for button {}, handled {}",
                    MOD_ID,
                    event.getButton(),
                    event.wasHandled());
            event.setResult(Result.ALLOW);
        });
        ScreenEvent.MouseButtonReleased.Post.BUS.addListener(event -> {
            LOGGER.info(
                    "[{}] ScreenEvent.MouseButtonReleased.Post for button {}, handled {}",
                    MOD_ID,
                    event.getButton(),
                    event.wasHandled());
            event.setResult(Result.DENY);
        });
        LOGGER.info("[{}] constructed", MOD_ID);
    }
}
