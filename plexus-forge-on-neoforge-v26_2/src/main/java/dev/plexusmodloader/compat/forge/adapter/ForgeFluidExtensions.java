package dev.plexusmodloader.compat.forge.adapter;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.environment.FogEnvironment;
import net.minecraft.resources.Identifier;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * NeoForge's client extensions of a fluid type that pass on the overlay texture and the fog of a Forge mod's (ADR-0051
 * 88). The overlay itself is left to a subclass, as its hook differs between releases (ADR-0051 156): {@link
 * FluidOverlayAdapter} up to 26.2 and {@code FluidOverlayExtractionAdapter} from 26.3.
 *
 * <p>Thread: the render thread.
 */
class ForgeFluidExtensions implements net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions {

    final IClientFluidTypeExtensions forge;

    ForgeFluidExtensions(IClientFluidTypeExtensions forge) {
        this.forge = forge;
    }

    @Override
    public Identifier getRenderOverlayTexture(Minecraft minecraft) {
        return forge.getRenderOverlayTexture(minecraft);
    }

    @Override
    public void modifyFogColor(
            Camera camera,
            float partialTick,
            ClientLevel level,
            int renderDistance,
            float darkenWorldAmount,
            Vector4f fluidFogColor) {
        Vector3f color = forge.modifyFogColor(
                camera,
                partialTick,
                level,
                renderDistance,
                darkenWorldAmount,
                new Vector3f(fluidFogColor.x, fluidFogColor.y, fluidFogColor.z));
        if (color != null) {
            fluidFogColor.set(color.x, color.y, color.z, fluidFogColor.w);
        }
    }

    @Override
    public void modifyFogRender(
            Camera camera, FogEnvironment environment, float renderDistance, float partialTick, FogData fogData) {
        forge.modifyFogRender(camera, camera.getFluidInCamera(), partialTick, fogData, fogData.color);
    }
}
