package dev.plexusmodloader.compat.forge.fml;

import dev.plexusmodloader.compat.forge.ForgeEventGetters;
import dev.plexusmodloader.compat.forge.ForgeEventPairs;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraftforge.eventbus.api.bus.CancellableEventBus;
import net.minecraftforge.eventbus.api.bus.EventBus;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.IEventBus;

/**
 * Forge on NeoForge, F-N3 (ADR-0051): listens on NeoForge's game bus for each event of {@link
 * ForgeEventPairs#GAME_EVENTS} and posts Forge's event of the pair to Forge's own bus for it (the event class's static
 * {@code BUS}, in Forge's {@code universal} jar among the loader libraries).
 *
 * <p>The classes of both events are found by name in the game class loader and used through {@link
 * MethodHandles#publicLookup()}: NeoForge's events are in FML's game layer, which this library module does not read,
 * and public lookup needs no read edge for public members of exported packages.
 *
 * <p>Thread: {@link #install} on FML's construct stage; the listeners run on whichever thread NeoForge posts on.
 */
final class ForgeGameEvents {

    private static final MethodHandle TIME_LEFT;
    private static final MethodHandle SIDE;
    private static final MethodHandle NOT;
    private static final MethodHandle OPPOSITE;
    private static final MethodHandle CONSUMER;

    static {
        try {
            MethodHandles.Lookup own = MethodHandles.lookup();
            TIME_LEFT = own.findStatic(
                    ForgeGameEvents.class,
                    "timeLeft",
                    MethodType.methodType(BooleanSupplier.class, MethodHandle.class, Object.class));
            SIDE = own.findStatic(
                    ForgeGameEvents.class,
                    "side",
                    MethodType.methodType(net.minecraftforge.fml.LogicalSide.class, Object.class));
            NOT = own.findStatic(ForgeGameEvents.class, "not", MethodType.methodType(boolean.class, boolean.class));
            OPPOSITE =
                    own.findStatic(ForgeGameEvents.class, "opposite", MethodType.methodType(float.class, float.class));
            CONSUMER = own.findStatic(
                    ForgeGameEvents.class,
                    "consumer",
                    MethodType.methodType(Consumer.class, MethodHandle.class, Object.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static boolean installed;

    /** ADR-0051 77: the forwardings from NeoForge's mod bus ({@link ForgeEventPairs.Where#CLIENT_MOD_BUS}). */
    private static final List<ModBusForwarding> MOD_BUS = new ArrayList<>();

    private ForgeGameEvents() {}

    /**
     * Adds the listeners once, to NeoForge's {@code NeoForge.EVENT_BUS}; the pairs for a client game only ({@link
     * ForgeEventPairs.Where#CLIENT}) when {@code client}, as their events' members name client classes.
     *
     * @throws IllegalStateException when an event or member of a pair is not in this NeoForge or Forge release
     */
    static synchronized void install(ClassLoader game, boolean client, Consumer<String> log) {
        if (installed) {
            return;
        }
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        IEventBus neoForge;
        try {
            Class<?> holder = Class.forName("net.neoforged.neoforge.common.NeoForge", true, game);
            neoForge = (IEventBus) lookup.findStaticGetter(holder, "EVENT_BUS", IEventBus.class)
                    .invoke();
        } catch (Throwable e) {
            throw new IllegalStateException(
                    "NeoForge.EVENT_BUS could not be read, so Forge mods get no game events" + ": " + e, e);
        }
        List<Forwarding> forwardings = new ArrayList<>();
        for (ForgeEventPairs.Pair pair : ForgeEventPairs.GAME_EVENTS) {
            if (client || pair.where() == ForgeEventPairs.Where.ANY) {
                forwardings.add(Forwarding.of(pair, game, lookup));
            }
        }
        int paired = forwardings.size();
        for (ForgeEventPairs.Shaped shaped : ForgeEventPairs.RELEASE_EVENTS) {
            if (!client
                    && shaped.shapes().stream().allMatch(shape -> shape.where().clientOnly())) {
                continue;
            }
            List<String> unfit = new ArrayList<>();
            java.util.Optional<Forwarding> forwarding = shaped(shaped, game, lookup, unfit);
            if (forwarding.isPresent()) {
                if (forwarding.get().modBus()) {
                    MOD_BUS.add(new ModBusForwarding(forwarding.get()));
                } else {
                    forwardings.add(forwarding.get());
                }
                log.accept("Forge on NeoForge: " + shaped.forge() + " is passed on with its "
                        + forwarding.get().arguments() + "-argument constructor (ADR-0051 25)");
            } else {
                log.accept("Forge on NeoForge: " + shaped.forge()
                        + " is not passed on, because none of its constructors fits this NeoForge and Forge release;"
                        + " the Forge mods that name it are left out (ADR-0051 25): " + String.join(" / ", unfit));
            }
        }
        // ADR-0051 74: an event is passed on only by the pair of its most specific class, as Forge posts one event for
        // it (NeoForge's ClientChatReceivedEvent$Player is also a ClientChatReceivedEvent).
        for (Forwarding forwarding : forwardings) {
            List<Class<?>> narrower = forwardings.stream()
                    .<Class<?>>map(Forwarding::neoForge)
                    .filter(other -> other != forwarding.neoForge()
                            && forwarding.neoForge().isAssignableFrom(other))
                    .distinct()
                    .toList();
            forwarding.listen(neoForge, narrower);
        }
        installed = true;
        log.accept("Forge on NeoForge: " + paired
                + " NeoForge game event(s) passed on to Forge mods (experimental, F-N3)");
    }

    /**
     * Adds the listeners of the events NeoForge posts to every mod's bus to {@code modBus}, a Forge mod's container's
     * (ADR-0051 77); after {@link #install}. Each NeoForge event is passed on once, by the first Forge mod it reaches.
     */
    static synchronized void listenOnModBus(IEventBus modBus) {
        for (ModBusForwarding forwarding : MOD_BUS) {
            forwarding.listen(modBus);
        }
    }

    /** A forwarding from NeoForge's mod bus, where one event object comes to each container in turn. */
    private static final class ModBusForwarding {
        private final Forwarding forwarding;
        private Event last;

        ModBusForwarding(Forwarding forwarding) {
            this.forwarding = forwarding;
        }

        @SuppressWarnings("unchecked")
        void listen(IEventBus modBus) {
            modBus.addListener(EventPriority.NORMAL, false, (Class<Event>) forwarding.neoForge(), event -> {
                synchronized (this) {
                    if (event == last) {
                        return;
                    }
                    last = event;
                }
                forwarding.forward(event);
            });
        }
    }

    /**
     * The forwarding of the first shape of {@code shaped} whose events and members this release has, as the pre-launch
     * check picks it ({@code ForgeEventPairCheck.unshaped}); empty when none has, with why each did not fit added to
     * {@code unfit}.
     */
    private static java.util.Optional<Forwarding> shaped(
            ForgeEventPairs.Shaped shaped, ClassLoader game, MethodHandles.Lookup lookup, List<String> unfit) {
        for (ForgeEventPairs.Pair shape : shaped.shapes()) {
            try {
                return java.util.Optional.of(Forwarding.of(shape, game, lookup));
            } catch (GameMismatch e) {
                // The pre-launch check read only the universal jars and let in the mods naming the event: carrying on
                // would run them with a listener that is never called.
                throw e;
            } catch (IllegalStateException e) {
                unfit.add(e.getMessage());
            }
        }
        return java.util.Optional.empty();
    }

    /**
     * A shape that the pre-launch check found to hold in the universal jars needs a game member that the game does not
     * have; the Forge mods naming the event were let in, so the construction fails instead of leaving them a listener
     * that is never called.
     */
    private static final class GameMismatch extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        GameMismatch(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /**
     * ADR-0051 55 ({@link ForgeEventPairs.StackTooltipDisplay}): from an item stack, the tooltip display the game's
     * {@code ItemStack.getTooltipLines} reads before it builds the event, {@code stack.getOrDefault(
     * DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT)} ({@code javap}, Forge {@code 26.2} patched client jar
     * and the Minecraft {@code 26.1.2} client jar, 2026-12-06). The game's classes are found by name and not
     * initialized here (this runs at FML's construct stage); the two static fields are read on each call.
     */
    private static final class StackDisplay {
        private static final String COMPONENTS = "net.minecraft.core.component.DataComponents";
        private static final String COMPONENT_TYPE = "net.minecraft.core.component.DataComponentType";
        private static final String DISPLAY = "net.minecraft.world.item.component.TooltipDisplay";

        private StackDisplay() {}

        /**
         * A handle taking the stack ({@code stack}) and returning the display, typed as the game's {@code
         * TooltipDisplay}.
         *
         * @throws GameMismatch when the game lacks one of the members
         */
        static MethodHandle of(Class<?> stack, ClassLoader game, MethodHandles.Lookup lookup) {
            try {
                Class<?> components = Class.forName(COMPONENTS, false, game);
                Class<?> componentType = Class.forName(COMPONENT_TYPE, false, game);
                Class<?> display = Class.forName(DISPLAY, false, game);
                MethodHandle getOrDefault = lookup.findVirtual(
                        stack, "getOrDefault", MethodType.methodType(Object.class, componentType, Object.class));
                MethodHandle component = lookup.findStaticGetter(components, "TOOLTIP_DISPLAY", componentType);
                MethodHandle fallback = lookup.findStaticGetter(display, "DEFAULT", display)
                        .asType(MethodType.methodType(Object.class));
                MethodHandle withFallback = MethodHandles.collectArguments(getOrDefault, 2, fallback);
                return MethodHandles.collectArguments(withFallback, 1, component)
                        .asType(MethodType.methodType(display, stack));
            } catch (ReflectiveOperationException | RuntimeException e) {
                throw new GameMismatch(
                        "Forge on NeoForge cannot take the tooltip display from the item stack in this game, which"
                                + " the pre-launch check expects (ADR-0051 55): " + e,
                        e);
            }
        }
    }

    /** A NeoForge event and how its Forge event is built (from {@code arguments} values) and posted. */
    private record Forwarding(
            Class<? extends Event> neoForge,
            EventBus<?> bus,
            MethodHandle factory,
            boolean cancellable,
            int arguments,
            ResultWriteBack result,
            List<Carried> carried,
            java.util.function.Predicate<Object> when,
            boolean modBus) {

        static Forwarding of(ForgeEventPairs.Pair pair, ClassLoader game, MethodHandles.Lookup lookup) {
            try {
                Class<? extends Event> neoForge =
                        Class.forName(pair.neoForge(), false, game).asSubclass(Event.class);
                Class<?> forge = Class.forName(pair.forge(), true, game);
                List<Class<?>> types = new ArrayList<>();
                List<MethodHandle> values = new ArrayList<>();
                ResultWriteBack result = null;
                for (ForgeEventPairs.Argument argument : pair.arguments()) {
                    switch (argument) {
                        case ForgeEventPairs.Getter getter -> {
                            Method method = ForgeEventGetters.getter(neoForge, getter.method());
                            types.add(method.getReturnType());
                            values.add(lookup.unreflect(method)
                                    .asType(MethodType.methodType(method.getReturnType(), Object.class)));
                        }
                        case ForgeEventPairs.TimeLeft timeLeft -> {
                            Method method = neoForge.getMethod(timeLeft.method());
                            if (method.getReturnType() != boolean.class) {
                                throw new NoSuchMethodException(pair.neoForge() + "." + timeLeft.method() + "()Z");
                            }
                            MethodHandle hasTime =
                                    lookup.unreflect(method).asType(MethodType.methodType(boolean.class, Object.class));
                            types.add(BooleanSupplier.class);
                            values.add(MethodHandles.insertArguments(TIME_LEFT, 0, hasTime));
                        }
                        case ForgeEventPairs.Constant constant -> {
                            types.add(boolean.class);
                            values.add(MethodHandles.dropArguments(
                                    MethodHandles.constant(boolean.class, constant.value()), 0, Object.class));
                        }
                        case ForgeEventPairs.Negated negated -> {
                            Method method = neoForge.getMethod(negated.method());
                            if (method.getReturnType() != boolean.class) {
                                throw new NoSuchMethodException(pair.neoForge() + "." + negated.method() + "()Z");
                            }
                            types.add(boolean.class);
                            values.add(MethodHandles.filterReturnValue(
                                    lookup.unreflect(method).asType(MethodType.methodType(boolean.class, Object.class)),
                                    NOT));
                        }
                        case ForgeEventPairs.AsFloat asFloat -> {
                            Method method = ForgeEventGetters.getter(neoForge, asFloat.method());
                            if (method.getReturnType() != float.class && method.getReturnType() != double.class) {
                                throw new NoSuchMethodException(pair.neoForge() + "." + asFloat.method()
                                        + "() returns neither a float nor a double");
                            }
                            types.add(float.class);
                            values.add(MethodHandles.explicitCastArguments(
                                    lookup.unreflect(method), MethodType.methodType(float.class, Object.class)));
                        }
                        case ForgeEventPairs.Opposite opposite -> {
                            Method method = neoForge.getMethod(opposite.method());
                            if (method.getReturnType() != float.class) {
                                throw new NoSuchMethodException(pair.neoForge() + "." + opposite.method() + "()F");
                            }
                            types.add(float.class);
                            values.add(MethodHandles.filterReturnValue(
                                    lookup.unreflect(method).asType(MethodType.methodType(float.class, Object.class)),
                                    OPPOSITE));
                        }
                        case ForgeEventPairs.Side side -> {
                            types.add(net.minecraftforge.fml.LogicalSide.class);
                            values.add(SIDE);
                        }
                        case ForgeEventPairs.HeldResult held -> {
                            types.add(net.minecraftforge.common.util.Result.Holder.class);
                            values.add(MethodHandles.dropArguments(
                                    lookup.findConstructor(
                                            net.minecraftforge.common.util.Result.Holder.class,
                                            MethodType.methodType(void.class)),
                                    0,
                                    Object.class));
                            result = ResultWriteBack.of(neoForge, forge, held.setter(), lookup);
                        }
                        case ForgeEventPairs.StackTooltipDisplay display -> {
                            Method stack = ForgeEventGetters.getter(neoForge, display.stackGetter());
                            MethodHandle fromStack = StackDisplay.of(stack.getReturnType(), game, lookup);
                            types.add(fromStack.type().returnType());
                            values.add(MethodHandles.filterArguments(
                                    fromStack,
                                    0,
                                    lookup.unreflect(stack)
                                            .asType(MethodType.methodType(stack.getReturnType(), Object.class))));
                        }
                        case ForgeEventPairs.ListenerConsumer consumer -> {
                            Method method = null;
                            for (Method candidate : neoForge.getMethods()) {
                                if (candidate.getName().equals(consumer.method())
                                        && candidate.getParameterCount() == 1
                                        && !candidate.getParameterTypes()[0].isPrimitive()) {
                                    method = candidate;
                                }
                            }
                            if (method == null) {
                                throw new NoSuchMethodException(pair.neoForge() + "." + consumer.method() + "(object)");
                            }
                            MethodHandle call = lookup.unreflect(method)
                                    .asType(MethodType.methodType(void.class, Object.class, Object.class));
                            types.add(Consumer.class);
                            values.add(MethodHandles.insertArguments(CONSUMER, 0, call));
                        }
                        case ForgeEventPairs.Narrowed narrowed -> {
                            Class<?> type = Class.forName(narrowed.type(), false, game);
                            types.add(type);
                            values.add(lookup.unreflect(ForgeEventGetters.getter(neoForge, narrowed.method()))
                                    .asType(MethodType.methodType(type, Object.class)));
                        }
                        case ForgeEventPairs.PartialTick partialTick -> {
                            Method tracker = ForgeEventGetters.getter(neoForge, partialTick.trackerGetter());
                            types.add(float.class);
                            values.add(MethodHandles.filterReturnValue(
                                    lookup.unreflect(tracker)
                                            .asType(MethodType.methodType(tracker.getReturnType(), Object.class)),
                                    partialTick(tracker.getReturnType(), lookup)));
                        }
                    }
                }
                MethodHandle constructor = lookup.findConstructor(forge, MethodType.methodType(void.class, types));
                MethodHandle factory = MethodHandles.permuteArguments(
                                MethodHandles.filterArguments(constructor, 0, values.toArray(MethodHandle[]::new)),
                                MethodType.methodType(forge, Object.class),
                                new int[types.size()])
                        .asType(MethodType.methodType(Object.class, Object.class));
                EventBus<?> bus = (EventBus<?>) forge.getField("BUS").get(null);
                boolean cancellable = bus instanceof CancellableEventBus<?>;
                if (cancellable && !ICancellableEvent.class.isAssignableFrom(neoForge)) {
                    throw new IllegalStateException(
                            pair.forge() + " " + "is cancellable, unlike" + " " + pair.neoForge());
                }
                List<Carried> carried = new ArrayList<>();
                for (ForgeEventPairs.WriteBack writeBack : pair.writeBacks()) {
                    carried.add(Carried.of(writeBack, neoForge, forge, lookup));
                }
                return new Forwarding(
                        neoForge,
                        bus,
                        factory,
                        cancellable,
                        types.size(),
                        result,
                        List.copyOf(carried),
                        pair.onlyWhen().isPresent() ? when(pair.onlyWhen().get(), neoForge, lookup) : event -> true,
                        pair.where() == ForgeEventPairs.Where.CLIENT_MOD_BUS);
            } catch (GameMismatch e) {
                throw e;
            } catch (ReflectiveOperationException | RuntimeException e) {
                throw new IllegalStateException(
                        "Cannot pass on " + pair.neoForge() + " -> " + pair.forge() + ": " + e, e);
            }
        }

        /** Whether an event's enum getter gives the constant of {@code when} (ADR-0051 163). */
        private static java.util.function.Predicate<Object> when(
                ForgeEventPairs.OnlyWhen when, Class<?> neoForge, MethodHandles.Lookup lookup)
                throws ReflectiveOperationException {
            Method method = neoForge.getMethod(when.method());
            Object expected = method.getReturnType().getField(when.constant()).get(null);
            MethodHandle getter = lookup.unreflect(method).asType(MethodType.methodType(Object.class, Object.class));
            return event -> {
                try {
                    return (Object) getter.invokeExact(event) == expected;
                } catch (RuntimeException | Error e) {
                    throw e;
                } catch (Throwable e) {
                    throw new IllegalStateException(e);
                }
            };
        }

        /** Listens on {@code neoForgeBus} for events of this pair's class that are none of {@code narrower}. */
        <T extends Event> void listen(IEventBus neoForgeBus, List<Class<?>> narrower) {
            @SuppressWarnings("unchecked")
            Class<T> type = (Class<T>) neoForge;
            if (narrower.isEmpty()) {
                neoForgeBus.addListener(EventPriority.NORMAL, false, type, this::forward);
                return;
            }
            neoForgeBus.addListener(EventPriority.NORMAL, false, type, event -> {
                for (Class<?> other : narrower) {
                    if (other.isInstance(event)) {
                        return;
                    }
                }
                forward(event);
            });
        }

        void forward(Event event) {
            if (!bus.hasListeners() || !when.test(event)) {
                return;
            }
            Object forgeEvent;
            try {
                forgeEvent = (Object) factory.invokeExact((Object) event);
            } catch (RuntimeException | Error e) {
                throw e;
            } catch (Throwable e) {
                throw new IllegalStateException(e);
            }
            Object[] built = new Object[carried.size()];
            for (int i = 0; i < built.length; i++) {
                built[i] = carried.get(i).read(forgeEvent);
            }
            boolean cancelled = post(bus, forgeEvent);
            for (int i = 0; i < built.length; i++) {
                carried.get(i).writeIfChanged(event, forgeEvent, built[i]);
            }
            if (cancelled && cancellable) {
                ((ICancellableEvent) event).setCanceled(true);
            }
            if (result != null) {
                result.write(event, forgeEvent);
            }
        }
    }

    /**
     * A value Forge's listeners set, written back to NeoForge's event (ADR-0051 61, {@link ForgeEventPairs.WriteBack}):
     * only when it is not the value Forge's event was built with, so that what NeoForge's earlier listeners set stays
     * when Forge's leave it alone.
     *
     * @param constants for a {@link ForgeEventPairs.ResultWrittenBack}, NeoForge's constants for Forge's {@code ALLOW},
     *     {@code DENY} and {@code DEFAULT}, in that order; empty for a value written as it is
     * @param nullCancels whether a {@code null} from Forge's getter cancels NeoForge's event (ADR-0051 65)
     */
    private record Carried(
            String name, MethodHandle getter, MethodHandle setter, List<Object> constants, boolean nullCancels) {

        static Carried of(
                ForgeEventPairs.WriteBack writeBack, Class<?> neoForge, Class<?> forge, MethodHandles.Lookup lookup)
                throws ReflectiveOperationException {
            Method getter = forge.getMethod(writeBack.forgeGetter());
            if (writeBack instanceof ForgeEventPairs.OppositeWrittenBack opposite) {
                Method setter = neoForge.getMethod(opposite.neoForgeSetter(), float.class);
                return new Carried(
                        opposite.forgeGetter(),
                        lookup.unreflect(getter).asType(MethodType.methodType(Object.class, Object.class)),
                        MethodHandles.filterArguments(
                                        lookup.unreflect(setter)
                                                .asType(MethodType.methodType(void.class, Object.class, float.class)),
                                        1,
                                        OPPOSITE)
                                .asType(MethodType.methodType(void.class, Object.class, Object.class)),
                        List.of(),
                        false);
            }
            if (getter.getReturnType().isPrimitive() && writeBack instanceof ForgeEventPairs.ValueWrittenBack value) {
                // ADR-0051 66: a primitive value, boxed by the getter's handle and unboxed by the setter's.
                if (value.nullCancels()) {
                    throw new IllegalStateException(forge.getName() + "." + value.forgeGetter() + "() returns "
                            + getter.getReturnType() + ", which is never null");
                }
                Method setter = neoForge.getMethod(value.neoForgeSetter(), getter.getReturnType());
                return new Carried(
                        value.forgeGetter(),
                        lookup.unreflect(getter).asType(MethodType.methodType(Object.class, Object.class)),
                        lookup.unreflect(setter).asType(MethodType.methodType(void.class, Object.class, Object.class)),
                        List.of(),
                        false);
            }
            Method setter = null;
            for (Method method : neoForge.getMethods()) {
                if (method.getName().equals(writeBack.neoForgeSetter())
                        && method.getParameterCount() == 1
                        && !method.getParameterTypes()[0].isPrimitive()) {
                    setter = method;
                }
            }
            if (setter == null) {
                throw new NoSuchMethodException(neoForge.getName() + "." + writeBack.neoForgeSetter() + "(object)");
            }
            Class<?> taken = setter.getParameterTypes()[0];
            List<Object> constants = switch (writeBack) {
                case ForgeEventPairs.ValueWrittenBack value -> {
                    if (!taken.isAssignableFrom(getter.getReturnType())) {
                        throw new NoSuchMethodException(neoForge.getName() + "." + value.neoForgeSetter() + "("
                                + getter.getReturnType().getName() + ")");
                    }
                    if (value.nullCancels() && !ICancellableEvent.class.isAssignableFrom(neoForge)) {
                        throw new IllegalStateException(
                                neoForge.getName() + " cannot be cancelled for a null " + value.forgeGetter() + "()");
                    }
                    yield List.of();
                }
                case ForgeEventPairs.OppositeWrittenBack opposite ->
                    throw new IllegalStateException(opposite + " is made above");
                case ForgeEventPairs.ResultWrittenBack ignored -> {
                    if (getter.getReturnType() != net.minecraftforge.common.util.Result.class || !taken.isEnum()) {
                        throw new NoSuchMethodException(forge.getName() + "." + writeBack.forgeGetter()
                                + "() as Result, to " + neoForge.getName() + "." + writeBack.neoForgeSetter()
                                + "(enum)");
                    }
                    yield List.of(
                            ResultWriteBack.constant(taken, "TRUE"),
                            ResultWriteBack.constant(taken, "FALSE"),
                            ResultWriteBack.constant(taken, "DEFAULT"));
                }
            };
            return new Carried(
                    writeBack.forgeGetter(),
                    lookup.unreflect(getter).asType(MethodType.methodType(Object.class, Object.class)),
                    lookup.unreflect(setter).asType(MethodType.methodType(void.class, Object.class, Object.class)),
                    constants,
                    writeBack instanceof ForgeEventPairs.ValueWrittenBack value && value.nullCancels());
        }

        Object read(Object forgeEvent) {
            try {
                return (Object) getter.invokeExact(forgeEvent);
            } catch (RuntimeException | Error e) {
                throw e;
            } catch (Throwable e) {
                throw new IllegalStateException(e);
            }
        }

        void writeIfChanged(Event neoForgeEvent, Object forgeEvent, Object built) {
            Object value = read(forgeEvent);
            if (value == null && nullCancels && built != null) {
                ((ICancellableEvent) neoForgeEvent).setCanceled(true);
                return;
            }
            if (value == null || value.equals(built)) {
                return;
            }
            Object written = value;
            if (!constants.isEmpty()) {
                written = value == net.minecraftforge.common.util.Result.ALLOW
                        ? constants.get(0)
                        : value == net.minecraftforge.common.util.Result.DENY ? constants.get(1) : constants.get(2);
            }
            try {
                setter.invokeExact((Object) neoForgeEvent, written);
            } catch (RuntimeException | Error e) {
                throw e;
            } catch (Throwable e) {
                throw new IllegalStateException("Cannot write back " + name + ": " + e, e);
            }
        }
    }

    /**
     * Sets the result Forge's listeners left in Forge's event on NeoForge's (ADR-0051 31, {@link
     * ForgeEventPairs.HeldResult}): {@code ALLOW} as {@code FORCE_HANDLED}, {@code DENY} as {@code FORCE_UNHANDLED}.
     */
    private record ResultWriteBack(MethodHandle holder, MethodHandle setter, Object handled, Object unhandled) {

        static ResultWriteBack of(Class<?> neoForge, Class<?> forge, String setterName, MethodHandles.Lookup lookup)
                throws ReflectiveOperationException {
            MethodHandle holder = lookup.findVirtual(
                            forge,
                            "resultHolder",
                            MethodType.methodType(net.minecraftforge.common.util.Result.Holder.class))
                    .asType(MethodType.methodType(net.minecraftforge.common.util.Result.Holder.class, Object.class));
            Method setter = null;
            for (Method method : neoForge.getMethods()) {
                if (method.getName().equals(setterName)
                        && method.getParameterCount() == 1
                        && method.getParameterTypes()[0].isEnum()) {
                    setter = method;
                }
            }
            if (setter == null) {
                throw new NoSuchMethodException(neoForge.getName() + "." + setterName + "(enum)");
            }
            Class<?> type = setter.getParameterTypes()[0];
            return new ResultWriteBack(
                    holder,
                    lookup.unreflect(setter).asType(MethodType.methodType(void.class, Object.class, Object.class)),
                    constant(type, "FORCE_HANDLED"),
                    constant(type, "FORCE_UNHANDLED"));
        }

        private static Object constant(Class<?> type, String name) throws NoSuchFieldException {
            for (Object constant : type.getEnumConstants()) {
                if (((Enum<?>) constant).name().equals(name)) {
                    return constant;
                }
            }
            throw new NoSuchFieldException(type.getName() + "." + name);
        }

        void write(Event neoForgeEvent, Object forgeEvent) {
            try {
                net.minecraftforge.common.util.Result value =
                        ((net.minecraftforge.common.util.Result.Holder) holder.invokeExact(forgeEvent)).get();
                if (value == net.minecraftforge.common.util.Result.ALLOW) {
                    setter.invokeExact((Object) neoForgeEvent, handled);
                } else if (value == net.minecraftforge.common.util.Result.DENY) {
                    setter.invokeExact((Object) neoForgeEvent, unhandled);
                }
            } catch (RuntimeException | Error e) {
                throw e;
            } catch (Throwable e) {
                throw new IllegalStateException(e);
            }
        }
    }

    /** Posts {@code event} to Forge's {@code bus}; whether a listener cancelled it. */
    @SuppressWarnings("unchecked")
    static boolean post(EventBus<?> bus, Object event) {
        return ((EventBus<net.minecraftforge.eventbus.internal.Event>) bus)
                .post((net.minecraftforge.eventbus.internal.Event) event);
    }

    /**
     * ADR-0051 77 ({@link ForgeEventPairs.PartialTick}): from the game's delta tracker ({@code type}), its {@code
     * getGameTimeDeltaPartialTick(false)}.
     *
     * @throws GameMismatch when the game's tracker has no such method
     */
    private static MethodHandle partialTick(Class<?> type, MethodHandles.Lookup lookup) {
        try {
            return MethodHandles.insertArguments(
                    lookup.findVirtual(
                            type, "getGameTimeDeltaPartialTick", MethodType.methodType(float.class, boolean.class)),
                    1,
                    false);
        } catch (ReflectiveOperationException e) {
            throw new GameMismatch(
                    "Forge on NeoForge cannot read the partial tick from " + type.getName() + " (ADR-0051 77): " + e,
                    e);
        }
    }

    private static BooleanSupplier timeLeft(MethodHandle hasTime, Object event) {
        return () -> {
            try {
                return (boolean) hasTime.invokeExact(event);
            } catch (RuntimeException | Error e) {
                throw e;
            } catch (Throwable e) {
                throw new IllegalStateException(e);
            }
        };
    }

    private static boolean not(boolean value) {
        return !value;
    }

    /** ADR-0051 M3: {@code value} with its sign turned, but never {@code -0.0}, which is not equal to {@code 0.0}. */
    private static float opposite(float value) {
        return 0.0F - value;
    }

    /** ADR-0051 65 ({@link ForgeEventPairs.ListenerConsumer}): hands each value to {@code call} on {@code event}. */
    private static Consumer<Object> consumer(MethodHandle call, Object event) {
        return value -> {
            try {
                call.invokeExact(event, value);
            } catch (RuntimeException | Error e) {
                throw e;
            } catch (Throwable e) {
                throw new IllegalStateException(e);
            }
        };
    }

    private static net.minecraftforge.fml.LogicalSide side(Object event) {
        return ForgeSideHooks.effectiveSide();
    }
}
