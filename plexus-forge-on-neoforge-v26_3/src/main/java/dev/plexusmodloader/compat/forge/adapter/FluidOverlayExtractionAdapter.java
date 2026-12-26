package dev.plexusmodloader.compat.forge.adapter;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraftforge.client.IRenderCallback;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;

/**
 * The overlay of a Forge mod's fluid type on 26.3 (ADR-0051 156), whose game extracts the player's state before it
 * draws. Forge's {@code renderOverlay(Minecraft, PlayerRenderState)} returns a callback the game keeps in the state;
 * NeoForge's {@code extractOverlay} puts a renderer into the state itself.
 *
 * <p>Forge's {@code LevelExtractor} sets {@code PlayerRenderState.waterOverlay} for every fluid the eyes are in before it
 * asks the extension, and Forge's own callback reads it. NeoForge's sets it for water only, so this sets it first, with
 * the values of Forge's. When the extension returns no callback, Forge's game draws the vanilla overlay from that field,
 * and so does NeoForge's ({@code javap -c} of both {@code LevelExtractor}s and {@code ScreenEffectRenderer}s, Forge
 * {@code 26.3-66.1.12}, NeoForge {@code 26.3.0.119}).
 *
 * <p>Thread: the render thread.
 */
public final class FluidOverlayExtractionAdapter implements ForgeAdapter {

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
        public void extractOverlay(
                Minecraft minecraft, LocalPlayer player, PlayerRenderState state, BlockPos eyes, float brightness) {
            state.waterOverlay = new PlayerRenderState.WaterOverlay(
                    ARGB.colorFromFloat(0.1F, brightness, brightness, brightness),
                    -player.getYRot() / 64.0F,
                    player.getXRot() / 64.0F);
            IRenderCallback overlay = forge.renderOverlay(minecraft, state);
            if (overlay != null) {
                state.customFluidOverlayRenderer =
                        (playerState, camera, collector, poseStack, sprites, partialTick, firstPerson) -> {
                            overlay.render(poseStack, collector);
                            return true;
                        };
            }
        }
    }
}
