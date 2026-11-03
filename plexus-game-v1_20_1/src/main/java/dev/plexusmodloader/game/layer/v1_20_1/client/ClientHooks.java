package dev.plexusmodloader.game.layer.v1_20_1.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.EntityType;
import org.joml.Matrix4f;

/**
 * Client-only hooks for Minecraft 1.20.1.
 */
public final class ClientHooks {

    private ClientHooks() {}

    /** Before the return of {@code EntityRenderers.createEntityRenderers}. */
    public static Map<EntityType<?>, EntityRenderer<?>> onCreateEntityRenderers(
            EntityRendererProvider.Context context, Map<EntityType<?>, EntityRenderer<?>> renderers) {
        return renderers;
    }

    /** Before the return of {@code Gui.render(GuiGraphics, float)}. */
    public static void onRenderHud(Gui gui, GuiGraphics graphics, float partialTick) {}

    /** Before the return of {@code LevelRenderer.renderLevel}. */
    public static void onRenderLevel(
            LevelRenderer levelRenderer,
            PoseStack poseStack,
            float partialTick,
            long finishTimeNano,
            boolean renderBlockOutline,
            Camera camera,
            GameRenderer gameRenderer,
            LightTexture lightTexture,
            Matrix4f projectionMatrix) {}

    /** Before the return of {@code GameRenderer.getFov}. */
    public static double onGetFov(
            GameRenderer renderer, Camera camera, float partialTick, boolean useFOVSetting, double fov) {
        return fov;
    }
}
