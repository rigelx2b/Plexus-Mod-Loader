package dev.plexusmodloader.compat.forge.adapter;

import com.google.common.collect.ImmutableMap;
import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraftforge.client.event.RegisterPictureInPictureRendererEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.RegisterPictureInPictureRenderersEvent;
import net.neoforged.neoforge.client.gui.PictureInPictureRendererRegistration;

/**
 * Forge's picture-in-picture renderers next to NeoForge's (ADR-0051 97). MinecraftForge's {@code GuiRenderer} keeps one
 * renderer for each render state class, made once: the game's list, the renderers its {@code
 * RegisterPictureInPictureRendererEvent} gets, in a map {@code pictureInPictureRenderers}. NeoForge's keeps a pool of
 * renderers for each class instead ({@code PictureInPictureRendererPool}), made by a factory per state on screen and closed
 * when a frame no longer uses them, from {@code RegisterPictureInPictureRenderersEvent}'s {@code (Class, Supplier)}
 * registrations ({@code javap}, Forge {@code 26.2-65.1.9}, NeoForge {@code 26.2.0.95}).
 *
 * <p>A Forge renderer keeps working as on MinecraftForge: each is made once and stays open, and NeoForge's pool gets a
 * factory of {@link Shared} views of it. A view hands {@code prepare} to the Forge renderer, may be reused for any state,
 * and closes only what the view itself holds. So two states of one class in a frame are drawn one after the other by the
 * one Forge renderer, as on MinecraftForge; the Forge renderer is never closed, also not when the game stops.
 *
 * <p>The renderers come from Forge's event, posted once when NeoForge posts its own, and from a Forge mod's mixin that
 * adds to {@code GuiRenderer}'s constructor argument ({@link #withRenderers}, moved there by {@code
 * ForeignMixinRetarget.Kind.CONVERTED_LIST}). A mixin's reads of {@code pictureInPictureRenderers} come to {@link
 * #renderers} ({@code ForeignMixinRetarget.Kind.MISSING_FIELD}); that map holds these Forge renderers only, not the game's
 * or NeoForge mods'.
 *
 * <p>Thread: the render thread, which makes the game's {@code GuiRenderer}.
 */
public final class PictureInPictureAdapter implements ForgeAdapter {

    /** The Forge renderers by render state class, in the order they came. */
    private static volatile Map<Class<? extends PictureInPictureRenderState>, PictureInPictureRenderer<?>> renderers =
            Map.of();

    private static boolean posted;

    @Override
    public void install(AdapterHost host) {
        Field registrations = registrations();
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
                    new RegisterPictureInPictureRendererEvent(List.of(), builder));
            builder.buildOrThrow().values().forEach(PictureInPictureAdapter::add);
        }
        Set<Class<?>> taken = stateClasses(registered);
        for (PictureInPictureRenderer<?> renderer : renderers.values()) {
            if (taken.add(renderer.getRenderStateClass())) {
                registerShared(event, renderer);
            }
        }
    }

    private static <T extends PictureInPictureRenderState> void registerShared(
            RegisterPictureInPictureRenderersEvent event, PictureInPictureRenderer<T> renderer) {
        event.register(renderer.getRenderStateClass(), () -> new Shared<>(renderer));
    }

    /**
     * In place of a Forge mod's reads of {@code GuiRenderer.pictureInPictureRenderers}: the Forge renderers by state
     * class. Read-only; empty before any came.
     *
     * @param guiRenderer the game's {@code GuiRenderer}, whose field the mixin read; the renderers are the same for each
     */
    public static Map<Class<? extends PictureInPictureRenderState>, PictureInPictureRenderer<?>> renderers(
            Object guiRenderer) {
        return renderers;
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
        Set<Class<?>> taken = stateClasses(registrations);
        for (PictureInPictureRenderer<?> renderer : forgeRenderers) {
            if (taken.add(renderer.getRenderStateClass())) {
                add(renderer);
                result.add(registration(renderer));
            }
        }
        return List.copyOf(result);
    }

    private static <T extends PictureInPictureRenderState> PictureInPictureRendererRegistration<T> registration(
            PictureInPictureRenderer<T> renderer) {
        return new PictureInPictureRendererRegistration<>(renderer.getRenderStateClass(), () -> new Shared<>(renderer));
    }

    private static synchronized void add(PictureInPictureRenderer<?> renderer) {
        Map<Class<? extends PictureInPictureRenderState>, PictureInPictureRenderer<?>> next =
                new LinkedHashMap<>(renderers);
        next.putIfAbsent(renderer.getRenderStateClass(), renderer);
        renderers = Collections.unmodifiableMap(next);
    }

    private static Set<Class<?>> stateClasses(List<?> registrations) {
        Set<Class<?>> classes = new HashSet<>();
        for (Object registration : registrations) {
            classes.add(((PictureInPictureRendererRegistration<?>) registration).stateClass());
        }
        return classes;
    }

    private static Field registrations() {
        for (Field field : RegisterPictureInPictureRenderersEvent.class.getDeclaredFields()) {
            if (field.getType() == List.class) {
                field.setAccessible(true);
                return field;
            }
        }
        throw new IllegalStateException("NeoForge's RegisterPictureInPictureRenderersEvent holds no list");
    }

    /**
     * A view of one Forge renderer for NeoForge's pool. Its own textures stay unmade, as {@code prepare} is the Forge
     * renderer's; {@code close} frees only the view's projection buffer.
     */
    static final class Shared<T extends PictureInPictureRenderState> extends PictureInPictureRenderer<T> {

        private final PictureInPictureRenderer<T> renderer;

        Shared(PictureInPictureRenderer<T> renderer) {
            this.renderer = renderer;
        }

        @Override
        public void prepare(T state, GuiRenderState guiState, FeatureRenderDispatcher dispatcher, int guiScale) {
            renderer.prepare(state, guiState, dispatcher, guiScale);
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
        protected void renderToTexture(T state, PoseStack poseStack, SubmitNodeCollector collector) {
            throw new IllegalStateException("A view of a Forge picture-in-picture renderer draws through it");
        }

        @Override
        protected String getTextureLabel() {
            return "plexus_forge_picture_in_picture";
        }
    }
}
