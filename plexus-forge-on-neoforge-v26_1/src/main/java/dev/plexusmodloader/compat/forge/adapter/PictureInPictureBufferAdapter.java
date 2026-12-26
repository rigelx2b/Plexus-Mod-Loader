package dev.plexusmodloader.compat.forge.adapter;

import com.google.common.collect.ImmutableMap;
import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraftforge.client.event.RegisterPictureInPictureRendererEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.RegisterPictureInPictureRenderersEvent;
import net.neoforged.neoforge.client.gui.PictureInPictureRendererRegistration;

/**
 * Forge's picture-in-picture renderers next to NeoForge's (ADR-0051 97, 160) on 26.1, 26.1.1 and 26.1.2. It does what
 * {@link PictureInPictureAdapter} does from 26.2 on, for the older shape: a renderer draws into a {@code BufferSource} it
 * is made with, Forge's event hands that buffer source to its listeners, and NeoForge's registrations are {@code
 * Function<BufferSource, PictureInPictureRenderer>}s ({@code javap}, Forge {@code 26.1-62.0.9} and {@code 26.1.2-64.1.7},
 * NeoForge {@code 26.1.0.19-beta} and {@code 26.1.2.130}).
 *
 * <p>NeoForge posts its event while {@code Minecraft}'s constructor makes the {@code GameRenderer}, after it has set
 * {@code renderBuffers}. The {@code GuiRenderer} gets the buffer source of those render buffers, so Forge's listeners get
 * the same one from there.
 *
 * <p>Thread: the render thread, which makes the game's {@code GuiRenderer}.
 */
public final class PictureInPictureBufferAdapter implements ForgeAdapter {

    private static boolean posted;

    @Override
    public void install(AdapterHost host) {
        Field registrations = PictureInPictureRenderers.registrations();
        host.mod().addListener(EventPriority.NORMAL, false, RegisterPictureInPictureRenderersEvent.class, event -> {
            try {
                register(event, (List<?>) registrations.get(event));
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    /**
     * Posts Forge's event the first time, and registers each Forge renderer whose state class NeoForge's event does not
     * have yet. Forge's event leaves out the game's own state classes; NeoForge's {@code createPools} refuses a class
     * twice.
     */
    private static synchronized void register(RegisterPictureInPictureRenderersEvent event, List<?> registered) {
        if (!posted) {
            posted = true;
            ImmutableMap.Builder<Class<? extends PictureInPictureRenderState>, PictureInPictureRenderer<?>> builder =
                    ImmutableMap.builder();
            RegisterPictureInPictureRendererEvent.BUS.post(
                    new RegisterPictureInPictureRendererEvent(List.of(), buffers(), builder));
            builder.buildOrThrow().values().forEach(PictureInPictureRenderers::add);
        }
        Set<Class<?>> taken = PictureInPictureRenderers.stateClasses(registered);
        for (PictureInPictureRenderer<?> renderer : PictureInPictureRenderers.all()) {
            if (taken.add(renderer.getRenderStateClass())) {
                registerShared(event, renderer);
            }
        }
    }

    private static MultiBufferSource.BufferSource buffers() {
        return Minecraft.getInstance().renderBuffers().bufferSource();
    }

    private static <T extends PictureInPictureRenderState> void registerShared(
            RegisterPictureInPictureRenderersEvent event, PictureInPictureRenderer<T> renderer) {
        event.register(renderer.getRenderStateClass(), buffers -> new Shared<>(buffers, renderer));
    }

    /**
     * In place of a Forge mod's change of {@code GuiRenderer}'s constructor argument: {@code registrations}, NeoForge's
     * argument, with a registration for each of {@code forgeRenderers} whose state class it does not have.
     *
     * @param registrations NeoForge's {@code List<PictureInPictureRendererRegistration<?>>}
     * @param forgeRenderers what the mod's handler returned for an empty list: the renderers it adds
     */
    public static List<PictureInPictureRendererRegistration<?>> withRenderers(
            List<PictureInPictureRendererRegistration<?>> registrations,
            List<PictureInPictureRenderer<?>> forgeRenderers) {
        List<PictureInPictureRendererRegistration<?>> result = new ArrayList<>(registrations);
        Set<Class<?>> taken = PictureInPictureRenderers.stateClasses(registrations);
        for (PictureInPictureRenderer<?> renderer : forgeRenderers) {
            if (taken.add(renderer.getRenderStateClass())) {
                PictureInPictureRenderers.add(renderer);
                result.add(registration(renderer));
            }
        }
        return List.copyOf(result);
    }

    private static <T extends PictureInPictureRenderState> PictureInPictureRendererRegistration<T> registration(
            PictureInPictureRenderer<T> renderer) {
        return new PictureInPictureRendererRegistration<>(
                renderer.getRenderStateClass(), buffers -> new Shared<>(buffers, renderer));
    }

    /**
     * A view of one Forge renderer for NeoForge's pool. Its own textures stay unmade, as {@code prepare} is the Forge
     * renderer's; {@code close} frees only the view's projection buffer.
     */
    static final class Shared<T extends PictureInPictureRenderState> extends PictureInPictureRenderer<T> {

        private final PictureInPictureRenderer<T> renderer;

        Shared(MultiBufferSource.BufferSource buffers, PictureInPictureRenderer<T> renderer) {
            super(buffers);
            this.renderer = renderer;
        }

        @Override
        public void prepare(T state, GuiRenderState guiState, int guiScale) {
            renderer.prepare(state, guiState, guiScale);
        }

        @Override
        public Class<T> getRenderStateClass() {
            return renderer.getRenderStateClass();
        }

        @Override
        public boolean canBeReusedFor(T state, int width, int height) {
            return true;
        }

        @Override
        protected void renderToTexture(T state, PoseStack poseStack) {
            throw new IllegalStateException("A view of a Forge picture-in-picture renderer draws through it");
        }

        @Override
        protected String getTextureLabel() {
            return "plexus_forge_picture_in_picture";
        }
    }
}
