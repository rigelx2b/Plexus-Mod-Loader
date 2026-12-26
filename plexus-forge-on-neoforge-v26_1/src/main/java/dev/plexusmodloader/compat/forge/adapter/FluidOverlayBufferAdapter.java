package dev.plexusmodloader.compat.forge.adapter;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;

/**
 * The overlay of a Forge mod's fluid type (ADR-0051 88, 160) on 26.1, 26.1.1 and 26.1.2, where both loaders' extensions
 * have {@code renderOverlay(Minecraft, PoseStack, MultiBufferSource)}. {@link FluidOverlayAdapter} is for 26.2, whose hook
 * takes a {@code SubmitNodeCollector}.
 *
 * <p>Thread: the render thread.
 */
public final class FluidOverlayBufferAdapter implements ForgeAdapter {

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
        public void renderOverlay(Minecraft minecraft, PoseStack poseStack, MultiBufferSource collector) {
            forge.renderOverlay(minecraft, poseStack, collector);
        }
    }
}
