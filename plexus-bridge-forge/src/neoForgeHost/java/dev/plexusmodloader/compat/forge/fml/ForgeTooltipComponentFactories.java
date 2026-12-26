package dev.plexusmodloader.compat.forge.fml;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraftforge.eventbus.api.bus.EventBus;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;

/**
 * Forge on NeoForge, ADR-0051 decision 66: Forge's {@code RegisterClientTooltipComponentFactoriesEvent} from NeoForge's,
 * in a client game. NeoForge posts its event once, to every mod's bus in mod order, from {@code
 * ClientTooltipComponentManager.init} in {@code ClientHooks.initClientHooks}, after the Forge mods held back are
 * constructed ({@link ForgeLateMods}); MinecraftForge posts its own once, to the event's static {@code BUS}. Both events
 * are built on a map, which their {@code register(Class, Function)} puts each factory in. The first time a Forge mod's
 * bus gets NeoForge's event, the host posts Forge's event on a new map and registers each factory Forge's listeners put
 * there with NeoForge's public {@code register}, so no private field is read.
 *
 * <p>Thread: {@link #listen} on FML's construct stage; the listener runs on the client thread making the game.
 */
final class ForgeTooltipComponentFactories {

    static final String NEOFORGE_EVENT =
            "net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent";
    static final String FORGE_EVENT = "net.minecraftforge.client.event.RegisterClientTooltipComponentFactoriesEvent";

    private static boolean looked;
    private static ForgeTooltipComponentFactories forwarding;
    private static Object lastPosted;

    private final Class<? extends Event> neoForge;
    private final MethodHandle forgeEvent;
    private final MethodHandle register;
    private final EventBus<?> bus;
    private final Consumer<String> log;

    private ForgeTooltipComponentFactories(ClassLoader game, Consumer<String> log) throws ReflectiveOperationException {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        neoForge = Class.forName(NEOFORGE_EVENT, false, game).asSubclass(Event.class);
        Class<?> forge = Class.forName(FORGE_EVENT, true, game);
        forgeEvent = lookup.findConstructor(forge, MethodType.methodType(void.class, Map.class))
                .asType(MethodType.methodType(Object.class, Map.class));
        Method method = neoForge.getMethod("register", Class.class, Function.class);
        register = lookup.unreflect(method)
                .asType(MethodType.methodType(void.class, Object.class, Class.class, Function.class));
        bus = (EventBus<?>) forge.getField("BUS").get(null);
        this.log = log;
    }

    /**
     * Adds the listener to a Forge mod's NeoForge mod bus {@code modBus}; the events are found the first time. When an
     * event or member is not in this release, nothing is passed on: the pre-launch check ({@code
     * ForgeEventPairCheck.missingTooltipComponentFactories}) left out the mods that name Forge's event.
     */
    static synchronized void listen(IEventBus modBus, ClassLoader game, Consumer<String> log) {
        if (!looked) {
            looked = true;
            try {
                forwarding = new ForgeTooltipComponentFactories(game, log);
                log.accept("Forge on NeoForge: NeoForge's tooltip component factory registration passed on to Forge"
                        + " mods (experimental, ADR-0051 66)");
            } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                log.accept("Forge on NeoForge: NeoForge's tooltip component factory registration is not passed on in"
                        + " this release (" + e + "); Forge mods get no " + FORGE_EVENT + " (ADR-0051 66)");
            }
        }
        if (forwarding != null) {
            forwarding.listenOn(modBus);
        }
    }

    @SuppressWarnings("unchecked")
    private void listenOn(IEventBus modBus) {
        modBus.addListener(
                EventPriority.NORMAL, false, (Class<Event>) neoForge, ForgeTooltipComponentFactories::forward);
    }

    private static void forward(Event event) {
        ForgeTooltipComponentFactories current;
        synchronized (ForgeTooltipComponentFactories.class) {
            if (event == lastPosted) {
                return;
            }
            lastPosted = event;
            current = forwarding;
        }
        current.pass(event);
    }

    private void pass(Event event) {
        Map<Class<?>, Function<?, ?>> factories = new LinkedHashMap<>();
        try {
            ForgeGameEvents.post(bus, (Object) forgeEvent.invokeExact((Map<?, ?>) factories));
            for (Map.Entry<Class<?>, Function<?, ?>> factory : factories.entrySet()) {
                register.invokeExact((Object) event, (Class<?>) factory.getKey(), (Function<?, ?>) factory.getValue());
            }
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
        log.accept("Forge on NeoForge: " + factories.size() + " Forge tooltip component factory(ies) registered with"
                + " NeoForge (ADR-0051 66)");
    }
}
