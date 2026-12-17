package dev.plexusmodloader.compat.forge.fml;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.util.function.Consumer;
import net.minecraftforge.eventbus.api.bus.EventBus;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;

/**
 * Forge on NeoForge, ADR-0051 decision 74: Forge's {@code ContainerScreenEvent$Render$Background} and {@code
 * $Foreground} from NeoForge's {@code ScreenEvent$Render$Background} and {@code $Foreground}, in a client game, for a
 * container screen only.
 *
 * <p>What {@code javap} showed (Forge {@code 26.2-65.1.9} and NeoForge {@code 26.2.0.95} patched client jars,
 * 2026-12-18): Forge's {@code AbstractContainerScreen.extractContents} posts its background event right after {@code
 * Screen.extractRenderState} (the screen's widgets) and its foreground event after the slots, while the pose is still
 * moved to the container's corner ({@code leftPos}, {@code topPos}). NeoForge has no container events: its {@code
 * Screen.extractRenderStateWithTooltipAndSubtitles} posts {@code Render$Background} right after {@code
 * extractBackground}, before the widgets, and {@code AbstractContainerScreen.extractRenderState} posts {@code
 * Render$Foreground} right after {@code extractContents}, after the pose is moved back. Both games then draw the
 * carried item and the tooltip.
 *
 * <p>So the foreground is passed on with the pose moved to the container's corner for Forge's listeners, as Forge's
 * patch has it, and moved back after. The background is passed on where NeoForge posts it, so what Forge's listeners
 * draw there is under the screen's widgets, where Forge draws it over them; that is the one difference. The mouse
 * position is the screen's in both.
 *
 * <p>Classes and members are found by name in the game class loader. {@code leftPos} and {@code topPos} are protected
 * fields of a class in an automatic module, whose packages are open.
 *
 * <p>Thread: {@link #install} on FML's construct stage; the listeners run on the render thread.
 */
final class ForgeContainerScreenEvents {

    static final String NEOFORGE_BACKGROUND = "net.neoforged.neoforge.client.event.ScreenEvent$Render$Background";
    static final String NEOFORGE_FOREGROUND = "net.neoforged.neoforge.client.event.ScreenEvent$Render$Foreground";
    static final String FORGE_BACKGROUND = "net.minecraftforge.client.event.ContainerScreenEvent$Render$Background";
    static final String FORGE_FOREGROUND = "net.minecraftforge.client.event.ContainerScreenEvent$Render$Foreground";
    static final String CONTAINER_SCREEN = "net.minecraft.client.gui.screens.inventory.AbstractContainerScreen";

    private static boolean installed;

    private final Class<?> containerScreen;
    private final MethodHandle screen;
    private final MethodHandle graphics;
    private final MethodHandle mouseX;
    private final MethodHandle mouseY;
    private final MethodHandle leftPos;
    private final MethodHandle topPos;
    private final MethodHandle pose;
    private final MethodHandle push;
    private final MethodHandle translate;
    private final MethodHandle pop;
    private final MethodHandle background;
    private final MethodHandle foreground;
    private final EventBus<?> backgroundBus;
    private final EventBus<?> foregroundBus;

    private ForgeContainerScreenEvents(Class<?> neoForgeBackground, ClassLoader game)
            throws ReflectiveOperationException {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        containerScreen = Class.forName(CONTAINER_SCREEN, false, game);
        screen = getter(lookup, neoForgeBackground, "getScreen");
        graphics = getter(lookup, neoForgeBackground, "getGuiGraphics");
        mouseX = lookup.unreflect(neoForgeBackground.getMethod("getMouseX"))
                .asType(MethodType.methodType(int.class, Object.class));
        mouseY = lookup.unreflect(neoForgeBackground.getMethod("getMouseY"))
                .asType(MethodType.methodType(int.class, Object.class));
        leftPos = field(containerScreen, "leftPos");
        topPos = field(containerScreen, "topPos");
        Class<?> graphicsType = neoForgeBackground.getMethod("getGuiGraphics").getReturnType();
        java.lang.reflect.Method poseMethod = graphicsType.getMethod("pose");
        pose = lookup.unreflect(poseMethod).asType(MethodType.methodType(Object.class, Object.class));
        Class<?> stack = poseMethod.getReturnType();
        push = lookup.unreflect(stack.getMethod("pushMatrix")).asType(MethodType.methodType(void.class, Object.class));
        translate = lookup.unreflect(stack.getMethod("translate", float.class, float.class))
                .asType(MethodType.methodType(void.class, Object.class, float.class, float.class));
        pop = lookup.unreflect(stack.getMethod("popMatrix")).asType(MethodType.methodType(void.class, Object.class));
        MethodType constructor = MethodType.methodType(void.class, containerScreen, graphicsType, int.class, int.class);
        MethodType erased = MethodType.methodType(Object.class, Object.class, Object.class, int.class, int.class);
        Class<?> forgeBackground = Class.forName(FORGE_BACKGROUND, true, game);
        Class<?> forgeForeground = Class.forName(FORGE_FOREGROUND, true, game);
        background = lookup.findConstructor(forgeBackground, constructor).asType(erased);
        foreground = lookup.findConstructor(forgeForeground, constructor).asType(erased);
        backgroundBus = (EventBus<?>) forgeBackground.getField("BUS").get(null);
        foregroundBus = (EventBus<?>) forgeForeground.getField("BUS").get(null);
    }

    private static MethodHandle getter(MethodHandles.Lookup lookup, Class<?> owner, String name)
            throws ReflectiveOperationException {
        return lookup.unreflect(owner.getMethod(name)).asType(MethodType.methodType(Object.class, Object.class));
    }

    private static MethodHandle field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        if (field.getType() != int.class) {
            throw new NoSuchFieldException(owner.getName() + "." + name + ":I");
        }
        field.setAccessible(true);
        return MethodHandles.lookup().unreflectGetter(field).asType(MethodType.methodType(int.class, Object.class));
    }

    /**
     * Adds the two listeners once, to NeoForge's {@code NeoForge.EVENT_BUS}. When an event or member is not in this
     * release, nothing is passed on and the reason is logged; as for the name tag event (ADR-0051 52), no pre-launch
     * check looks at these classes, so the mods that name Forge's events still run, without them.
     */
    @SuppressWarnings("unchecked")
    static synchronized void install(ClassLoader game, Consumer<String> log) {
        if (installed) {
            return;
        }
        installed = true;
        ForgeContainerScreenEvents forwarding;
        IEventBus neoForgeBus;
        Class<? extends Event> neoForgeBackground;
        Class<? extends Event> neoForgeForeground;
        try {
            Class<?> holder = Class.forName("net.neoforged.neoforge.common.NeoForge", true, game);
            neoForgeBus = (IEventBus) MethodHandles.publicLookup()
                    .findStaticGetter(holder, "EVENT_BUS", IEventBus.class)
                    .invoke();
            neoForgeBackground = Class.forName(NEOFORGE_BACKGROUND, false, game).asSubclass(Event.class);
            neoForgeForeground = Class.forName(NEOFORGE_FOREGROUND, false, game).asSubclass(Event.class);
            forwarding = new ForgeContainerScreenEvents(neoForgeBackground, game);
        } catch (Throwable e) {
            log.accept("Forge on NeoForge: NeoForge's screen background and foreground events are not passed on as"
                    + " Forge's container screen events in this release (" + e + ") (ADR-0051 74)");
            return;
        }
        neoForgeBus.addListener(
                EventPriority.NORMAL, false, (Class<Event>) neoForgeBackground, forwarding::forwardBackground);
        neoForgeBus.addListener(
                EventPriority.NORMAL, false, (Class<Event>) neoForgeForeground, forwarding::forwardForeground);
        log.accept("Forge on NeoForge: Forge's container screen background and foreground events passed on from"
                + " NeoForge's screen events (experimental, ADR-0051 74)");
    }

    private void forwardBackground(Event event) {
        if (!backgroundBus.hasListeners()) {
            return;
        }
        try {
            Object shown = (Object) screen.invokeExact((Object) event);
            if (!containerScreen.isInstance(shown)) {
                return;
            }
            Object forge = (Object) background.invokeExact(
                    shown,
                    (Object) graphics.invokeExact((Object) event),
                    (int) mouseX.invokeExact((Object) event),
                    (int) mouseY.invokeExact((Object) event));
            ForgeGameEvents.post(backgroundBus, forge);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }

    private void forwardForeground(Event event) {
        if (!foregroundBus.hasListeners()) {
            return;
        }
        try {
            Object shown = (Object) screen.invokeExact((Object) event);
            if (!containerScreen.isInstance(shown)) {
                return;
            }
            Object drawn = (Object) graphics.invokeExact((Object) event);
            Object forge = (Object) foreground.invokeExact(
                    shown, drawn, (int) mouseX.invokeExact((Object) event), (int) mouseY.invokeExact((Object) event));
            Object matrices = (Object) pose.invokeExact(drawn);
            push.invokeExact(matrices);
            try {
                translate.invokeExact(
                        matrices, (float) (int) leftPos.invokeExact(shown), (float) (int) topPos.invokeExact(shown));
                ForgeGameEvents.post(foregroundBus, forge);
            } finally {
                pop.invokeExact(matrices);
            }
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }
}
