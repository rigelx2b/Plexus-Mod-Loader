package dev.plexusmodloader.compat.forge.adapter;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;

/**
 * The overlay of a Forge mod's fluid type (ADR-0051 88, 156) where both loaders' extensions have {@code
 * renderOverlay(Minecraft, PoseStack, SubmitNodeCollector)}, as on 26.2. From 26.3 both draw it another way, which
 * {@code FluidOverlayExtractionAdapter} passes on.
 *
 * <p>Thread: the render thread.
 */
public final class FluidOverlayAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        if (host.client()) {
            FluidExtensionsAdapter.overlays(Extensions::new);
        }
    }

    private static final class Extensions extends ForgeFluidExtensions {
        Extensions(IClientFluidTypeExtensions forge) {
            super(forge);
        }

        @Override
        public void renderOverlay(Minecraft minecraft, PoseStack poseStack, SubmitNodeCollector collector) {
            forge.renderOverlay(minecraft, poseStack, collector);
        }
    }
}
