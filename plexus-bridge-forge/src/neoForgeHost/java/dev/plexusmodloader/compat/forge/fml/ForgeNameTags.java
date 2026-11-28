package dev.plexusmodloader.compat.forge.fml;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.function.Consumer;
import net.minecraftforge.eventbus.api.bus.EventBus;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;

/**
 * Forge on NeoForge, ADR-0051 decision 52: Forge's {@code RenderNameTagEvent} from NeoForge's {@code
 * RenderNameTagEvent$DoRender}, in a client game. Both are posted from {@code EntityRenderer.submitNameDisplay}: Forge's
 * once, right after the pose is pushed, before the score line and the name are drawn; NeoForge's once for the score line
 * when the entity has one and once for the name, with the pose moved up a line between the two (compared with {@code
 * javap} on the 26.2 patched client jars). So the host posts Forge's event at the first of NeoForge's for the entity:
 * the score line's when there is one, else the name's, where the pose is the one Forge's listeners get. Forge's patch
 * reads no cancellation after its event, only its contents, and the scope leaves out the mods that set them, so nothing
 * is written back.
 *
 * <p>Classes are found by name in the game class loader and used through {@link MethodHandles#publicLookup()}.
 *
 * <p>Thread: {@link #install} on FML's construct stage; the listener runs on the render thread.
 */
final class ForgeNameTags {

    static final String NEOFORGE_EVENT = "net.neoforged.neoforge.client.event.RenderNameTagEvent$DoRender";
    static final String FORGE_EVENT = "net.minecraftforge.client.event.RenderNameTagEvent";
    static final String STATE = "net.minecraft.client.renderer.entity.state.EntityRenderState";

    private static boolean installed;

    private final MethodHandle content;
    private final MethodHandle state;
    private final MethodHandle renderer;
    private final MethodHandle pose;
    private final MethodHandle collector;
    private final MethodHandle camera;
    private final MethodHandle scoreText;
    private final MethodHandle nameTag;
    private final MethodHandle forgeEvent;
    private final EventBus<?> bus;

    private ForgeNameTags(Class<?> neoForge, ClassLoader game) throws ReflectiveOperationException {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        content = getter(lookup, neoForge, "getContent");
        state = getter(lookup, neoForge, "getEntityRenderState");
        renderer = getter(lookup, neoForge, "getEntityRenderer");
        pose = getter(lookup, neoForge, "getPoseStack");
        collector = getter(lookup, neoForge, "getSubmitNodeCollector");
        camera = getter(lookup, neoForge, "getCameraRenderState");
        Class<?> stateType = Class.forName(STATE, false, game);
        Class<?> component = neoForge.getMethod("getContent").getReturnType();
        scoreText = lookup.findGetter(stateType, "scoreText", component)
                .asType(MethodType.methodType(Object.class, Object.class));
        nameTag = lookup.findGetter(stateType, "nameTag", component)
                .asType(MethodType.methodType(Object.class, Object.class));
        Class<?> forge = Class.forName(FORGE_EVENT, true, game);
        forgeEvent = lookup.findConstructor(
                        forge,
                        MethodType.methodType(
                                void.class,
                                stateType,
                                neoForge.getMethod("getEntityRenderer").getReturnType(),
                                neoForge.getMethod("getPoseStack").getReturnType(),
                                neoForge.getMethod("getSubmitNodeCollector").getReturnType(),
                                neoForge.getMethod("getCameraRenderState").getReturnType()))
                .asType(MethodType.methodType(
                        Object.class, Object.class, Object.class, Object.class, Object.class, Object.class));
        bus = (EventBus<?>) forge.getField("BUS").get(null);
    }

    private static MethodHandle getter(MethodHandles.Lookup lookup, Class<?> owner, String name)
            throws ReflectiveOperationException {
        Method method = owner.getMethod(name);
        return lookup.unreflect(method).asType(MethodType.methodType(Object.class, Object.class));
    }

    /**
     * Adds the listener once, to NeoForge's {@code NeoForge.EVENT_BUS}. When an event or member is not in this release,
     * nothing is passed on and the reason is logged; no pre-launch check looks at these classes, so the mods that name
     * Forge's event still run, without it.
     */
    @SuppressWarnings("unchecked")
    static synchronized void install(ClassLoader game, Consumer<String> log) {
        if (installed) {
            return;
        }
        installed = true;
        ForgeNameTags forwarding;
        IEventBus neoForgeBus;
        Class<? extends Event> neoForge;
        try {
            Class<?> holder = Class.forName("net.neoforged.neoforge.common.NeoForge", true, game);
            neoForgeBus = (IEventBus) MethodHandles.publicLookup()
                    .findStaticGetter(holder, "EVENT_BUS", IEventBus.class)
                    .invoke();
            neoForge = Class.forName(NEOFORGE_EVENT, false, game).asSubclass(Event.class);
            forwarding = new ForgeNameTags(neoForge, game);
        } catch (Throwable e) {
            log.accept("Forge on NeoForge: NeoForge's name tag event is not passed on in this release (" + e
                    + "); Forge mods get no " + FORGE_EVENT + " (ADR-0051 52)");
            return;
        }
        neoForgeBus.addListener(EventPriority.NORMAL, false, (Class<Event>) neoForge, forwarding::forward);
        log.accept("Forge on NeoForge: NeoForge's name tag event passed on to Forge mods (experimental, ADR-0051 52)");
    }

    private void forward(Event event) {
        if (!bus.hasListeners()) {
            return;
        }
        try {
            Object state = (Object) this.state.invokeExact((Object) event);
            Object shown = (Object) content.invokeExact((Object) event);
            Object score = (Object) scoreText.invokeExact(state);
            boolean first = score != null ? shown == score : shown == (Object) nameTag.invokeExact(state);
            if (!first) {
                return;
            }
            Object forge = (Object) forgeEvent.invokeExact(
                    state,
                    (Object) renderer.invokeExact((Object) event),
                    (Object) pose.invokeExact((Object) event),
                    (Object) collector.invokeExact((Object) event),
                    (Object) camera.invokeExact((Object) event));
            ForgeGameEvents.post(bus, forge);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }
}
