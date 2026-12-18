package dev.plexusmodloader.compat.forge.adapter;

import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.color.block.BlockTintSources;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.environment.FogEnvironment;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.RegisterFluidModelsEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * The client extensions of a Forge mod's fluid types (ADR-0051 88). MinecraftForge's {@code FluidType} constructor calls
 * the type's {@code initializeClient(Consumer)} on a client, and its game reads the textures, tint and fog of the
 * extensions it gets. NeoForge's {@code FluidType} has no such method: its game takes them from {@code
 * RegisterClientExtensionsEvent} and the fluid models from {@code RegisterFluidModelsEvent}. Once the host renames
 * Forge's fluid classes (ADR-0051 72), a Forge mod's type is one of NeoForge's whose {@code initializeClient} nothing
 * calls; this adapter calls it on those events and hands NeoForge:
 *
 * <ul>
 *   <li>a NeoForge extension that passes on the overlay texture, the overlay, the fog color (Forge returns a {@code
 *       Vector3f}, NeoForge's caller gives the color to change) and the fog ranges (Forge's hook gets the camera's
 *       {@code FogType} and the fog color, NeoForge's the fog environment);
 *   <li>a fluid model for each fluid of the type, from the still and flowing textures, the overlay texture and a
 *       constant tint when the extension's {@code getTintColor()} is not white.
 * </ul>
 *
 * <p>A Forge mod's calls of Forge's {@code IClientFluidTypeExtensions.of} come here ({@code ForgeMemberCalls} in the
 * bridge API), as Forge's bodies read a field of MinecraftForge's {@code FluidType}: they answer the type's Forge
 * extensions, and for water and lava the textures and tint MinecraftForge's {@code ForgeMod} gives them.
 *
 * <p>Only types whose class declares {@code initializeClient} are handed over, so NeoForge's own and NeoForge mods'
 * types are left alone.
 *
 * <p>Thread: the render thread, on NeoForge's mod bus events.
 */
public final class FluidExtensionsAdapter implements ForgeAdapter {

    private static final int WHITE = 0xFFFFFFFF;

    /** MinecraftForge's water: its {@code ForgeMod} textures and the biome-less water tint. */
    private static final IClientFluidTypeExtensions WATER =
            vanilla("water_still", "water_flow", "water_overlay", 0xFF3F76E4);

    /** MinecraftForge's lava: its {@code ForgeMod} textures, without overlay or tint. */
    private static final IClientFluidTypeExtensions LAVA = vanilla("lava_still", "lava_flow", null, WHITE);

    private static final Map<FluidType, Optional<IClientFluidTypeExtensions>> FORGE = new ConcurrentHashMap<>();

    @Override
    public void install(AdapterHost host) {
        if (!host.client()) {
            return;
        }
        host.mod()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        RegisterClientExtensionsEvent.class,
                        FluidExtensionsAdapter::registerExtensions);
        host.mod()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        RegisterFluidModelsEvent.class,
                        FluidExtensionsAdapter::registerModels);
    }

    private static void registerExtensions(RegisterClientExtensionsEvent event) {
        for (FluidType type : NeoForgeRegistries.FLUID_TYPES) {
            Optional<IClientFluidTypeExtensions> forge = forge(type);
            if (forge.isPresent() && !event.isFluidTypeRegistered(type)) {
                event.registerFluidType(neoForge(forge.get()), type);
            }
        }
    }

    private static void registerModels(RegisterFluidModelsEvent event) {
        Map<FluidType, List<Fluid>> fluids = new java.util.LinkedHashMap<>();
        for (Fluid fluid : BuiltInRegistries.FLUID) {
            if (forge(fluid.getFluidType()).isPresent()) {
                fluids.computeIfAbsent(fluid.getFluidType(), type -> new ArrayList<>())
                        .add(fluid);
            }
        }
        fluids.forEach((type, typeFluids) -> {
            IClientFluidTypeExtensions forge = forge(type).orElseThrow();
            Identifier still = forge.getStillTexture();
            Identifier flowing = forge.getFlowingTexture();
            if (still == null || flowing == null) {
                return;
            }
            Identifier overlay = forge.getOverlayTexture();
            int tint = forge.getTintColor();
            BlockTintSource tintSource = tint == WHITE ? null : BlockTintSources.constant(tint);
            FluidModel.Unbaked model = new FluidModel.Unbaked(
                    new Material(still),
                    new Material(flowing),
                    overlay == null ? null : new Material(overlay),
                    tintSource);
            for (Fluid fluid : typeFluids) {
                event.register(model, fluid);
            }
        });
    }

    /** In place of Forge's {@code IClientFluidTypeExtensions.of(FluidState)}. */
    public static IClientFluidTypeExtensions of(FluidState state) {
        return of(state.getFluidType());
    }

    /** In place of Forge's {@code IClientFluidTypeExtensions.of(Fluid)}. */
    public static IClientFluidTypeExtensions of(Fluid fluid) {
        return of(fluid.getFluidType());
    }

    /**
     * In place of Forge's {@code IClientFluidTypeExtensions.of(FluidType)}: the Forge extensions of a Forge mod's type,
     * MinecraftForge's for water and lava, and Forge's {@code DEFAULT} for any other.
     */
    public static IClientFluidTypeExtensions of(FluidType type) {
        Optional<IClientFluidTypeExtensions> forge = forge(type);
        if (forge.isPresent()) {
            return forge.get();
        }
        if (type == NeoForgeMod.WATER_TYPE.value()) {
            return WATER;
        }
        if (type == NeoForgeMod.LAVA_TYPE.value()) {
            return LAVA;
        }
        return IClientFluidTypeExtensions.DEFAULT;
    }

    private static IClientFluidTypeExtensions vanilla(String still, String flowing, String overlay, int tint) {
        Identifier stillTexture = Identifier.withDefaultNamespace("block/" + still);
        Identifier flowingTexture = Identifier.withDefaultNamespace("block/" + flowing);
        Identifier overlayTexture = overlay == null ? null : Identifier.withDefaultNamespace("block/" + overlay);
        return new IClientFluidTypeExtensions() {
            @Override
            public Identifier getStillTexture() {
                return stillTexture;
            }

            @Override
            public Identifier getFlowingTexture() {
                return flowingTexture;
            }

            @Override
            public Identifier getOverlayTexture() {
                return overlayTexture;
            }

            @Override
            public int getTintColor() {
                return tint;
            }
        };
    }

    /**
     * The Forge extensions {@code type}'s {@code initializeClient} gives, the first time it is asked; empty when the
     * type's class does not declare that method (below NeoForge's {@code FluidType}) or gives none.
     *
     * @throws IllegalStateException when the method fails
     */
    static Optional<IClientFluidTypeExtensions> forge(FluidType type) {
        return FORGE.computeIfAbsent(type, FluidExtensionsAdapter::initializeClient);
    }

    private static Optional<IClientFluidTypeExtensions> initializeClient(FluidType type) {
        for (Class<?> owner = type.getClass();
                owner != null && owner != FluidType.class;
                owner = owner.getSuperclass()) {
            Method method;
            try {
                method = owner.getDeclaredMethod("initializeClient", Consumer.class);
            } catch (NoSuchMethodException e) {
                continue;
            }
            List<IClientFluidTypeExtensions> given = new ArrayList<>();
            try {
                method.setAccessible(true);
                method.invoke(type, (Consumer<IClientFluidTypeExtensions>) given::add);
            } catch (InvocationTargetException e) {
                throw new IllegalStateException(owner.getName() + ".initializeClient: " + e.getCause(), e.getCause());
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(owner.getName() + ".initializeClient: " + e, e);
            }
            return given.isEmpty() ? Optional.empty() : Optional.of(given.getLast());
        }
        return Optional.empty();
    }

    /** NeoForge's extension that passes on {@code forge}'s overlay and fog. */
    private static net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions neoForge(
            IClientFluidTypeExtensions forge) {
        return new net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions() {
            @Override
            public Identifier getRenderOverlayTexture(Minecraft minecraft) {
                return forge.getRenderOverlayTexture(minecraft);
            }

            @Override
            public void renderOverlay(Minecraft minecraft, PoseStack poseStack, SubmitNodeCollector collector) {
                forge.renderOverlay(minecraft, poseStack, collector);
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
                    Camera camera,
                    FogEnvironment environment,
                    float renderDistance,
                    float partialTick,
                    FogData fogData) {
                forge.modifyFogRender(camera, camera.getFluidInCamera(), partialTick, fogData, fogData.color);
            }
        };
    }
}
