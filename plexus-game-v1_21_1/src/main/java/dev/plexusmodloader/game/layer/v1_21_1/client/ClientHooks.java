package dev.plexusmodloader.game.layer.v1_21_1.client;

import java.util.Map;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.world.entity.EntityType;
import org.joml.Matrix4f;

/** Client-only hooks for Minecraft 1.21.1. */
public final class ClientHooks {

    private ClientHooks() {}

    public static void sendToServer(ServerboundCustomPayloadPacket packet) {
        throw new UnsupportedOperationException("1.21.1 client layer is not ported yet");
    }

    /** Before the return of {@code EntityRenderers.createEntityRenderers}. */
    public static Map<EntityType<?>, EntityRenderer<?>> onCreateEntityRenderers(
            EntityRendererProvider.Context context, Map<EntityType<?>, EntityRenderer<?>> renderers) {
        return renderers;
    }

    /** Before the return of {@code Gui.render(GuiGraphics, DeltaTracker)}. */
    public static void onRenderHud(Gui gui, GuiGraphics graphics, DeltaTracker deltaTracker) {}

    /** Before the return of {@code LevelRenderer.renderLevel}. */
    public static void onRenderLevel(
            LevelRenderer levelRenderer,
            DeltaTracker deltaTracker,
            boolean renderBlockOutline,
            Camera camera,
            GameRenderer gameRenderer,
            LightTexture lightTexture,
            Matrix4f modelMatrix,
            Matrix4f projectionMatrix) {}

    /** Before the return of {@code GameRenderer.getFov}. */
    public static double onGetFov(
            GameRenderer renderer, Camera camera, float partialTick, boolean useFOVSetting, double fov) {
        return fov;
    }
}
