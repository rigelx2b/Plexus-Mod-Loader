package dev.plexusmodloader.compat.forge.adapter;

import java.lang.reflect.Field;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.neoforged.neoforge.client.event.RegisterPictureInPictureRenderersEvent;
import net.neoforged.neoforge.client.gui.PictureInPictureRendererRegistration;

/**
 * The Forge picture-in-picture renderers (ADR-0051 97, 160), the same on every 26.x release. {@link
 * PictureInPictureAdapter} (26.2 and later) and {@code PictureInPictureBufferAdapter} (26.1) put them here and hand them
 * to NeoForge, whose factories and renderers have another shape on 26.1.
 *
 * <p>Thread: the render thread adds; any thread may read.
 */
public final class PictureInPictureRenderers {

    /** The Forge renderers by render state class, in the order they came. */
    private static volatile Map<Class<? extends PictureInPictureRenderState>, PictureInPictureRenderer<?>> renderers =
            Map.of();

    private PictureInPictureRenderers() {}

    /** The Forge renderers, in the order they came. */
    static Collection<PictureInPictureRenderer<?>> all() {
        return renderers.values();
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

    static synchronized void add(PictureInPictureRenderer<?> renderer) {
        Map<Class<? extends PictureInPictureRenderState>, PictureInPictureRenderer<?>> next =
                new LinkedHashMap<>(renderers);
        next.putIfAbsent(renderer.getRenderStateClass(), renderer);
        renderers = Collections.unmodifiableMap(next);
    }

    static Set<Class<?>> stateClasses(List<?> registrations) {
        Set<Class<?>> classes = new HashSet<>();
        for (Object registration : registrations) {
            classes.add(((PictureInPictureRendererRegistration<?>) registration).stateClass());
        }
        return classes;
    }

    static Field registrations() {
        for (Field field : RegisterPictureInPictureRenderersEvent.class.getDeclaredFields()) {
            if (field.getType() == List.class) {
                field.setAccessible(true);
                return field;
            }
        }
        throw new IllegalStateException("NeoForge's RegisterPictureInPictureRenderersEvent holds no list");
    }
}
