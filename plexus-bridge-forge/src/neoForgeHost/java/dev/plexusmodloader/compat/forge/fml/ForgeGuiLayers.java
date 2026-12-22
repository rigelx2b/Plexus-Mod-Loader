package dev.plexusmodloader.compat.forge.fml;

import dev.plexusmodloader.compat.forge.ForgeGuiLayerTree;
import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import net.minecraftforge.eventbus.api.bus.EventBus;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;

/**
 * Forge on NeoForge, ADR-0051 decision 52: the GUI layers Forge mods add with Forge's {@code AddGuiOverlayLayersEvent},
 * drawn by NeoForge's GUI layer manager. MinecraftForge draws its HUD from its own layer tree ({@code ForgeLayeredDraw},
 * built by {@code init} and posted to the mods from {@code resolveLayers}); NeoForge draws a flat list of layers, to
 * which mods add with {@code RegisterGuiLayersEvent}, posted once to every mod's bus while the HUD is made.
 *
 * <p>The first time a Forge mod's bus gets NeoForge's event, the host builds a mirror of Forge's vanilla tree with
 * Forge's own {@code ForgeLayeredDraw}: the stacks and names {@code init} of this Forge release uses ({@link
 * ForgeGuiLayerTree}), with a placeholder that draws nothing in place of each vanilla layer. It posts Forge's event with
 * that root, so that the mods add and move their layers with Forge's own code, as on MinecraftForge. It then reads the
 * tree (Forge's private {@code order}, {@code namedLayers} and {@code subLayerStacks}, read only) in drawing order and
 * registers each layer that is not a placeholder with NeoForge, above the last one before it that NeoForge has: a mod
 * layer registered just before, or the NeoForge layer of the last vanilla placeholder that has one ({@link #NEOFORGE}).
 * With neither, the layer goes below all of NeoForge's. Each is wrapped as NeoForge's {@code GuiLayer}, whose {@code
 * render} calls the Forge layer's {@code extract} with the same arguments.
 *
 * <p>A vanilla layer whose placeholder a mod gave a condition ({@code addConditionTo}, ADR-0051 M1) is NeoForge's layer
 * wrapped with {@code wrapLayer}: Forge's own layer with the condition runs, and the placeholder in it draws NeoForge's
 * layer. Where NeoForge has no layer of that part, the condition is not applied and a warning names the layer.
 *
 * <p>A mod layer that ends up inside one of Forge's conditional stacks (the sleep stacks, shown while the HUD is not
 * hidden) is registered without that condition, and a warning names it; a layer at the root has no condition on
 * MinecraftForge either.
 *
 * <p>Thread: {@link #listen} on FML's construct stage; the listener runs on the client thread making the HUD.
 */
final class ForgeGuiLayers {

    static final String NEOFORGE_EVENT = "net.neoforged.neoforge.client.event.RegisterGuiLayersEvent";
    static final String NEOFORGE_LAYER = "net.neoforged.neoforge.client.gui.GuiLayer";
    static final String NEOFORGE_VANILLA = "net.neoforged.neoforge.client.gui.VanillaGuiLayers";
    static final String FORGE_EVENT = "net.minecraftforge.client.event.AddGuiOverlayLayersEvent";
    static final String FORGE_DRAW = "net.minecraftforge.client.gui.overlay.ForgeLayeredDraw";
    static final String FORGE_LAYER = "net.minecraftforge.client.gui.overlay.ForgeLayer";

    /**
     * Forge's vanilla layer names (fields of {@code ForgeLayeredDraw}) that draw what a NeoForge vanilla layer draws
     * (fields of {@code VanillaGuiLayers}): each pair draws the same part of the vanilla HUD, by the vanilla names both
     * loaders give it. Forge layers whose part NeoForge splits or names otherwise (the hotbar stack and its layers, the
     * health bar, the stratum change, the background) have none.
     */
    static final Map<String, String> NEOFORGE = Map.ofEntries(
            Map.entry("CAMERA_OVERLAY", "CAMERA_OVERLAYS"),
            Map.entry("CROSSHAIR", "CROSSHAIR"),
            Map.entry("VEHICLE_HEALTH", "VEHICLE_HEALTH"),
            Map.entry("EXPERIENCE_LEVEL", "EXPERIENCE_LEVEL"),
            Map.entry("SELECTED_ITEM_NAME", "SELECTED_ITEM_NAME"),
            Map.entry("POTION_EFFECTS", "EFFECTS"),
            Map.entry("BOSS_OVERLAY", "BOSS_OVERLAY"),
            Map.entry("SLEEP_OVERLAY", "SLEEP_OVERLAY"),
            Map.entry("DEMO_OVERLAY", "DEMO_OVERLAY"),
            Map.entry("SCOREBOARD", "SCOREBOARD_SIDEBAR"),
            Map.entry("HOTBAR_MESSAGE", "OVERLAY_MESSAGE"),
            Map.entry("TITLE_OVERLAY", "TITLE"),
            Map.entry("CHAT_OVERLAY", "CHAT"),
            Map.entry("TAB_LIST", "TAB_LIST"),
            Map.entry("SUBTITLE_OVERLAY", "SUBTITLE_OVERLAY"));

    private static boolean looked;
    private static ForgeGuiLayers forwarding;
    private static Object lastPosted;

    private final Class<? extends Event> neoForge;
    private final Class<?> draw;
    private final Class<?> forgeLayer;
    private final Class<?> neoForgeLayer;
    private final Class<?> identifier;
    private final Class<?> vanilla;
    private final ForgeGuiLayerTree.Stack tree;
    private final MethodHandle newDraw;
    private final MethodHandle addLayer;
    private final MethodHandle addStack;
    private final MethodHandle forgeEvent;
    private final MethodHandle registerAbove;
    private final MethodHandle registerBelowAll;
    private final Field order;
    private final Field namedLayers;
    private final Field subLayerStacks;
    private final EventBus<?> bus;
    private final MethodHandle wrapLayer;
    private final Consumer<String> log;

    private ForgeGuiLayers(ClassLoader game, Consumer<String> log) throws ReflectiveOperationException, IOException {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        neoForge = Class.forName(NEOFORGE_EVENT, false, game).asSubclass(Event.class);
        draw = Class.forName(FORGE_DRAW, true, game);
        forgeLayer = Class.forName(FORGE_LAYER, false, game);
        neoForgeLayer = Class.forName(NEOFORGE_LAYER, false, game);
        vanilla = Class.forName(NEOFORGE_VANILLA, true, game);
        Class<?> forge = Class.forName(FORGE_EVENT, true, game);
        identifier = draw.getField(ForgeGuiLayerTree.ROOT).getType();
        try (InputStream input = draw.getResourceAsStream(draw.getSimpleName() + ".class")) {
            if (input == null) {
                throw new IOException("no class file of " + FORGE_DRAW);
            }
            tree = ForgeGuiLayerTree.parse(input.readAllBytes());
        }
        newDraw = lookup.findConstructor(draw, MethodType.methodType(void.class, identifier))
                .asType(MethodType.methodType(Object.class, Object.class));
        addLayer = lookup.findVirtual(draw, "add", MethodType.methodType(draw, identifier, forgeLayer))
                .asType(MethodType.methodType(Object.class, Object.class, Object.class, Object.class));
        addStack = lookup.findVirtual(draw, "add", MethodType.methodType(draw, identifier, draw, BooleanSupplier.class))
                .asType(MethodType.methodType(
                        Object.class, Object.class, Object.class, Object.class, BooleanSupplier.class));
        forgeEvent = lookup.findConstructor(forge, MethodType.methodType(void.class, draw))
                .asType(MethodType.methodType(Object.class, Object.class));
        registerAbove = lookup.findVirtual(
                        neoForge,
                        "registerAbove",
                        MethodType.methodType(void.class, identifier, identifier, neoForgeLayer))
                .asType(MethodType.methodType(void.class, Object.class, Object.class, Object.class, Object.class));
        registerBelowAll = lookup.findVirtual(
                        neoForge, "registerBelowAll", MethodType.methodType(void.class, identifier, neoForgeLayer))
                .asType(MethodType.methodType(void.class, Object.class, Object.class, Object.class));
        order = field("order");
        namedLayers = field("namedLayers");
        subLayerStacks = field("subLayerStacks");
        bus = (EventBus<?>) forge.getField("BUS").get(null);
        wrapLayer = lookup.findVirtual(
                        neoForge, "wrapLayer", MethodType.methodType(void.class, identifier, UnaryOperator.class))
                .asType(MethodType.methodType(void.class, Object.class, Object.class, UnaryOperator.class));
        this.log = log;
    }

    private Field field(String name) throws NoSuchFieldException {
        Field field = draw.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    /**
     * Adds the listener to a Forge mod's NeoForge mod bus {@code modBus}; the classes are found the first time. When they
     * are not in this NeoForge or Forge release, or this release's tree cannot be read, nothing is passed on and the
     * reason is logged here. The pre-launch check reads the same tree from the Forge jar and leaves out the mods that
     * name Forge's layer classes when it does not read; it does not look at NeoForge's classes.
     */
    static synchronized void listen(IEventBus modBus, ClassLoader game, Consumer<String> log) {
        if (!looked) {
            looked = true;
            try {
                forwarding = new ForgeGuiLayers(game, log);
                log.accept("Forge on NeoForge: Forge's GUI overlay layers passed on to NeoForge's GUI layers"
                        + " (experimental, ADR-0051 52)");
            } catch (ReflectiveOperationException | IOException | LinkageError | RuntimeException e) {
                log.accept("Forge on NeoForge: Forge's GUI overlay layers are not passed on in this release (" + e
                        + "); Forge mods get no " + FORGE_EVENT + " (ADR-0051 52)");
            }
        }
        if (forwarding != null) {
            forwarding.listenOn(modBus);
        }
    }

    @SuppressWarnings("unchecked")
    private void listenOn(IEventBus modBus) {
        modBus.addListener(EventPriority.NORMAL, false, (Class<Event>) neoForge, ForgeGuiLayers::forward);
    }

    private static void forward(Event event) {
        ForgeGuiLayers current;
        synchronized (ForgeGuiLayers.class) {
            if (event == lastPosted) {
                return;
            }
            lastPosted = event;
            current = forwarding;
        }
        try {
            current.pass(event);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }

    private void pass(Event event) throws Throwable {
        Map<Object, Placeholder> placeholders = new HashMap<>();
        Object root = mirror(tree, placeholders);
        ForgeGameEvents.post(bus, (Object) forgeEvent.invokeExact(root));
        List<Drawn> drawn = new ArrayList<>();
        read(root, false, drawn);
        Object anchor = null;
        int registered = 0;
        for (Drawn item : drawn) {
            Placeholder placeholder = placeholders.get(item.name());
            if (placeholder != null) {
                String neoForgeField = NEOFORGE.get(fieldOf(item.name()));
                Object target = neoForgeField == null
                        ? null
                        : vanilla.getField(neoForgeField).get(null);
                if (item.layer() != placeholder.layer) {
                    condition(event, item, placeholder, target);
                }
                if (target != null) {
                    anchor = target;
                }
                continue;
            }
            Object wrapped = wrap(item.layer());
            if (anchor == null) {
                registerBelowAll.invokeExact((Object) event, item.name(), wrapped);
            } else {
                registerAbove.invokeExact((Object) event, anchor, item.name(), wrapped);
            }
            anchor = item.name();
            registered++;
            if (item.conditional()) {
                log.accept("Forge on NeoForge: Forge GUI layer " + item.name() + " is in one of Forge's conditional"
                        + " layer stacks; NeoForge draws it without that stack's condition (ADR-0051 52)");
            }
        }
        log.accept("Forge on NeoForge: " + registered + " Forge GUI layer(s) added to NeoForge's GUI layers");
    }

    /** Makes NeoForge's layer {@code target} run through Forge's changed layer {@code item} (ADR-0051 M1). */
    private void condition(Event event, Drawn item, Placeholder placeholder, Object target) throws Throwable {
        if (target == null) {
            log.accept("Forge on NeoForge: a Forge mod's condition on Forge's GUI layer " + item.name()
                    + " is not applied: NeoForge has no layer of that part (ADR-0051 M1)");
            return;
        }
        Object changed = wrap(item.layer());
        UnaryOperator<Object> wrapping = original -> {
            placeholder.original = original;
            return changed;
        };
        wrapLayer.invokeExact((Object) event, target, wrapping);
        log.accept("Forge on NeoForge: NeoForge's GUI layer " + target
                + " drawn under a Forge mod's condition (ADR-0051 M1)");
    }

    /** A vanilla layer in the mirror: it draws nothing, or NeoForge's layer once {@link #condition} gave it one. */
    private static final class Placeholder {
        final Object layer;
        volatile Object original;

        Placeholder(Class<?> forgeLayer, MethodHandle render) {
            layer = Proxy.newProxyInstance(
                    forgeLayer.getClassLoader(),
                    new Class<?>[] {forgeLayer},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "extract" -> {
                            Object drawn = original;
                            if (drawn != null) {
                                render.invoke(drawn, args[0], args[1]);
                            }
                            yield null;
                        }
                        case "toString" -> "Plexus Mod Loader's placeholder for a vanilla layer";
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "equals" -> proxy == args[0];
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
        }
    }

    /** Forge's field name of a vanilla layer name, for {@link #NEOFORGE}; {@code ""} when none is that name. */
    private String fieldOf(Object name) throws IllegalAccessException {
        for (Field field : draw.getFields()) {
            if (field.getType() == identifier && name.equals(field.get(null))) {
                return field.getName();
            }
        }
        return "";
    }

    private Object mirror(ForgeGuiLayerTree.Stack stack, Map<Object, Placeholder> placeholders) throws Throwable {
        MethodHandle render = MethodHandles.publicLookup().unreflect(renderMethod());
        Object made = (Object) newDraw.invokeExact(draw.getField(stack.field()).get(null));
        for (ForgeGuiLayerTree.Entry entry : stack.entries()) {
            switch (entry) {
                case ForgeGuiLayerTree.Layer layer -> {
                    Object name = draw.getField(layer.field()).get(null);
                    Placeholder placeholder = new Placeholder(forgeLayer, render);
                    placeholders.put(name, placeholder);
                    Object unused = (Object) addLayer.invokeExact(made, name, placeholder.layer);
                }
                case ForgeGuiLayerTree.Stack nested -> {
                    BooleanSupplier always = () -> true;
                    Object unused = (Object) addStack.invokeExact(
                            made, draw.getField(nested.field()).get(null), mirror(nested, placeholders), always);
                }
            }
        }
        return made;
    }

    private record Drawn(Object name, Object layer, boolean conditional) {}

    /** The layers of {@code stack} in drawing order, nested stacks expanded, as Forge's {@code resolveNested} does. */
    private void read(Object stack, boolean conditional, List<Drawn> into) throws IllegalAccessException {
        Map<?, ?> named = (Map<?, ?>) namedLayers.get(stack);
        Map<?, ?> nested = (Map<?, ?>) subLayerStacks.get(stack);
        for (Object name : (List<?>) order.get(stack)) {
            Object sub = nested.get(name);
            if (sub instanceof Map.Entry<?, ?> entry) {
                read(entry.getKey(), conditional || isConditional(name), into);
            } else {
                into.add(new Drawn(name, named.get(name), conditional));
            }
        }
    }

    /** Whether Forge's {@code init} adds the stack named {@code name} with a condition. */
    private boolean isConditional(Object name) throws IllegalAccessException {
        String field = fieldOf(name);
        return conditional(tree, field);
    }

    private static boolean conditional(ForgeGuiLayerTree.Stack stack, String field) {
        for (ForgeGuiLayerTree.Entry entry : stack.entries()) {
            if (entry instanceof ForgeGuiLayerTree.Stack nested
                    && (nested.field().equals(field) && nested.conditional() || conditional(nested, field))) {
                return true;
            }
        }
        return false;
    }

    private java.lang.reflect.Method renderMethod() throws NoSuchMethodException {
        java.lang.reflect.Method render = null;
        for (java.lang.reflect.Method method : neoForgeLayer.getMethods()) {
            if (method.getName().equals("render") && method.getParameterCount() == 2) {
                render = method;
            }
        }
        if (render == null) {
            throw new NoSuchMethodException(NEOFORGE_LAYER + ".render(GuiGraphicsExtractor, DeltaTracker)");
        }
        return render;
    }

    private Object wrap(Object layer) throws ReflectiveOperationException {
        java.lang.reflect.Method render = renderMethod();
        MethodHandle extract = MethodHandles.publicLookup()
                .findVirtual(forgeLayer, "extract", MethodType.methodType(void.class, render.getParameterTypes()));
        return Proxy.newProxyInstance(
                neoForgeLayer.getClassLoader(),
                new Class<?>[] {neoForgeLayer},
                (proxy, method, args) -> switch (method.getName()) {
                    case "render" -> {
                        extract.invoke(layer, args[0], args[1]);
                        yield null;
                    }
                    case "toString" -> "Forge GUI layer " + layer;
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }
}
