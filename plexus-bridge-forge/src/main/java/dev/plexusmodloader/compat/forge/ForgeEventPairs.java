package dev.plexusmodloader.compat.forge;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Forge on NeoForge, F-N3 ({@code docs/plans/FORGE_ON_NEOFORGE.md}, ADR-0051): the game events NeoForge posts that Forge
 * mods get as Forge's own event, as data. NeoForge's patches fire their event where Forge's patches fire Forge's; for
 * every pair the two patched games of Minecraft 26.2 were compared with {@code javap} (Forge 26.2-65.1.5 client jar and
 * universal jar, NeoForge 26.2.0.93 patched client jar and universal jar): both events are constructed in, or by a hook
 * called from, the same game methods, named in each pair's comment.
 *
 * <p>Each Forge event is built with its public constructor from {@link Pair#arguments()} in order and posted to its own
 * {@code BUS}; when Forge's bus is cancellable and a listener cancels, NeoForge's event is cancelled too. Names are
 * binary class names ({@code Outer$Inner}) and method names, so that this table names no Minecraft class.
 *
 * <p>Thread: immutable.
 */
public final class ForgeEventPairs {

    /** One constructor argument of the Forge event. */
    public sealed interface Argument
            permits Getter,
                    TimeLeft,
                    Side,
                    HeldResult,
                    StackTooltipDisplay,
                    Constant,
                    Negated,
                    ListenerConsumer,
                    PartialTick,
                    Narrowed,
                    Opposite,
                    AsFloat {}

    /** The value of the NeoForge event's public no-argument method {@code method}, of the same type. */
    public record Getter(String method) implements Argument {
        public Getter {
            Objects.requireNonNull(method, "method");
        }
    }

    /**
     * A {@code BooleanSupplier} over the NeoForge event's {@code boolean} method {@code method}: Forge's tick events take
     * the supplier the game passes, NeoForge's ask it through that method.
     */
    public record TimeLeft(String method) implements Argument {
        public TimeLeft {
            Objects.requireNonNull(method, "method");
        }
    }

    /**
     * Forge's {@code LogicalSide} of the thread NeoForge posts on (NeoForge's {@code EffectiveSide}). Forge takes it from
     * {@code Level.isClientSide()}; the client level ticks on the client thread and the server levels on the server
     * thread, so the two agree.
     */
    public record Side() implements Argument {}

    /**
     * A new Forge {@code Result$Holder} (ADR-0051 31). Once Forge's listeners ran, the host reads Forge's event's {@code
     * resultHolder()} and sets the result on NeoForge's event with its one-argument method {@code setter}: Forge's
     * {@code ALLOW} as {@code FORCE_HANDLED}, {@code DENY} as {@code FORCE_UNHANDLED}, and {@code DEFAULT} not at all.
     * The hooks of both games read the result the same way: {@code ALLOW} or {@code FORCE_HANDLED} means handled, {@code
     * DENY} or {@code FORCE_UNHANDLED} not handled, the default leaves what the screen said.
     */
    public record HeldResult(String setter) implements Argument {
        public HeldResult {
            Objects.requireNonNull(setter, "setter");
        }
    }

    /**
     * The tooltip display of the item stack the NeoForge event's public no-argument method {@code stackGetter} returns,
     * as the game's {@code ItemStack.getTooltipLines} takes it before it builds the event: the stack's tooltip display
     * component, or the default display when the stack has none (ADR-0051 55). For a release whose NeoForge event has
     * no getter for the display that Forge's event is built with. The host looks the game's members up by name (in
     * {@code ForgeGameEvents}), so this table still names no Minecraft class.
     */
    public record StackTooltipDisplay(String stackGetter) implements Argument {
        public StackTooltipDisplay {
            Objects.requireNonNull(stackGetter, "stackGetter");
        }
    }

    /**
     * A value Forge's listeners set on Forge's event that the host sets on NeoForge's once they ran (ADR-0051 61), when
     * it is no longer what Forge's event was built with: the game reads it from NeoForge's event, as Forge's patched
     * game reads it from Forge's.
     */
    public sealed interface WriteBack permits ValueWrittenBack, ResultWrittenBack, OppositeWrittenBack {
        /** The public no-argument method of Forge's event that returns the value. */
        String forgeGetter();

        /** The public one-argument method of NeoForge's event that takes it. */
        String neoForgeSetter();
    }

    /**
     * The value as it is: Forge's getter returns the type NeoForge's setter takes, a class or a primitive type (ADR-0051
     * 66). With {@code nullCancels}, a {@code null} that Forge's listeners leave cancels NeoForge's event instead
     * (ADR-0051 65): Forge's hook answers a cancelled event and a {@code null} value the same way, NeoForge's would take
     * the {@code null}. A primitive value is never {@code null}, so {@code nullCancels} does not fit it.
     */
    public record ValueWrittenBack(String forgeGetter, String neoForgeSetter, boolean nullCancels)
            implements WriteBack {
        public ValueWrittenBack {
            Objects.requireNonNull(forgeGetter, "forgeGetter");
            Objects.requireNonNull(neoForgeSetter, "neoForgeSetter");
        }

        /** A value whose {@code null} is not written back. */
        public ValueWrittenBack(String forgeGetter, String neoForgeSetter) {
            this(forgeGetter, neoForgeSetter, false);
        }
    }

    /**
     * A {@code Consumer} that hands what it accepts to the NeoForge event's public one-argument method {@code method}
     * (ADR-0051 65). Forge's {@code ScreenEvent$Init} takes the screen's own add and remove callbacks, which NeoForge's
     * event holds without a getter; its {@code addListener} and {@code removeListener} call them.
     */
    public record ListenerConsumer(String method) implements Argument {
        public ListenerConsumer {
            Objects.requireNonNull(method, "method");
        }
    }

    /**
     * Forge's {@code Result} as the constant of the enum NeoForge's setter takes: {@code ALLOW} as {@code TRUE}, {@code
     * DENY} as {@code FALSE}, {@code DEFAULT} as {@code DEFAULT}.
     */
    public record ResultWrittenBack(String forgeGetter, String neoForgeSetter) implements WriteBack {
        public ResultWrittenBack {
            Objects.requireNonNull(forgeGetter, "forgeGetter");
            Objects.requireNonNull(neoForgeSetter, "neoForgeSetter");
        }
    }

    /** The {@code float} of an {@link Opposite} argument, its sign turned back (ADR-0051 M3). */
    public record OppositeWrittenBack(String forgeGetter, String neoForgeSetter) implements WriteBack {
        public OppositeWrittenBack {
            Objects.requireNonNull(forgeGetter, "forgeGetter");
            Objects.requireNonNull(neoForgeSetter, "neoForgeSetter");
        }
    }

    /** The {@code boolean} {@code value}, the same for every event of the pair (ADR-0051 62). */
    public record Constant(boolean value) implements Argument {}

    /** The negation of the NeoForge event's public {@code boolean} method {@code method} (ADR-0051 62). */
    public record Negated(String method) implements Argument {
        public Negated {
            Objects.requireNonNull(method, "method");
        }
    }

    /**
     * The {@code float} partial tick of the game's delta tracker that the NeoForge event's public no-argument method
     * {@code trackerGetter} returns, as Forge's hook reads it before it builds its event: {@code
     * getGameTimeDeltaPartialTick(false)} (ADR-0051 77). The host looks that method up on the getter's type.
     */
    public record PartialTick(String trackerGetter) implements Argument {
        public PartialTick {
            Objects.requireNonNull(trackerGetter, "trackerGetter");
        }
    }

    /**
     * The value of the NeoForge event's public no-argument method {@code method} as the game class {@code type} (binary
     * name), narrower than the method's return type: both games build the event with that class (ADR-0051 78).
     */
    public record Narrowed(String method, String type) implements Argument {
        public Narrowed {
            Objects.requireNonNull(method, "method");
            Objects.requireNonNull(type, "type");
        }
    }

    /**
     * Passes a pair on only when the NeoForge event's public no-argument method {@code method}, which returns an enum,
     * gives the constant {@code constant} (ADR-0051 163).
     */
    public record OnlyWhen(String method, String constant) {
        public OnlyWhen {
            Objects.requireNonNull(method, "method");
            Objects.requireNonNull(constant, "constant");
        }
    }

    /**
     * The {@code float} the NeoForge event's public no-argument method {@code method} returns with its sign turned
     * (ADR-0051 M3): an angle both events have, which the two games turn in opposite directions.
     */
    public record Opposite(String method) implements Argument {
        public Opposite {
            Objects.requireNonNull(method, "method");
        }
    }

    /**
     * The {@code float} or {@code double} the NeoForge event's public no-argument method {@code method} returns, as the
     * {@code float} Forge's event takes (ADR-0051 M3): NeoForge has partial ticks as {@code double} before 26.3.
     */
    public record AsFloat(String method) implements Argument {
        public AsFloat {
            Objects.requireNonNull(method, "method");
        }
    }

    /** Where a pair is passed on. */
    public enum Where {
        /** In every game. */
        ANY,
        /**
         * In a client game only: both events name client classes in their members, which a dedicated server does not
         * have. The pre-launch check still checks the pair on every side.
         */
        CLIENT,
        /**
         * In a client game only, from NeoForge's mod bus (ADR-0051 77): NeoForge posts the event once to every mod's
         * bus, Forge once to the event's own, so the host passes each NeoForge event on once.
         */
        CLIENT_MOD_BUS;

        /** Whether the pair is for a client game only. */
        public boolean clientOnly() {
            return this != ANY;
        }
    }

    /**
     * NeoForge's event {@code neoForge} posted as Forge's {@code forge}, in the games {@code where} says, with what Forge's
     * listeners set carried back in {@code writeBacks}; with {@code onlyWhen}, only the events it holds for.
     */
    public record Pair(
            String neoForge,
            String forge,
            List<Argument> arguments,
            Where where,
            List<WriteBack> writeBacks,
            Optional<OnlyWhen> onlyWhen) {
        public Pair {
            Objects.requireNonNull(neoForge, "neoForge");
            Objects.requireNonNull(forge, "forge");
            arguments = List.copyOf(arguments);
            Objects.requireNonNull(where, "where");
            writeBacks = List.copyOf(writeBacks);
            Objects.requireNonNull(onlyWhen, "onlyWhen");
        }

        /** A pair passed on for every event of its class. */
        public Pair(String neoForge, String forge, List<Argument> arguments, Where where, List<WriteBack> writeBacks) {
            this(neoForge, forge, arguments, where, writeBacks, Optional.empty());
        }

        /** A pair that carries nothing back but a cancellation. */
        public Pair(String neoForge, String forge, List<Argument> arguments, Where where) {
            this(neoForge, forge, arguments, where, List.of());
        }

        /** A pair passed on in every game. */
        public Pair(String neoForge, String forge, List<Argument> arguments) {
            this(neoForge, forge, arguments, Where.ANY);
        }
    }

    private static final String NEOFORGE = "net.neoforged.neoforge.event.";
    private static final String NEOFORGE_CLIENT = "net.neoforged.neoforge.client.event.";
    private static final String FORGE = "net.minecraftforge.event.";
    private static final String FORGE_CLIENT = "net.minecraftforge.client.event.";

    /** The game bus events passed on. */
    public static final List<Pair> GAME_EVENTS = List.of(
            // MinecraftServer.tickServer: ForgeEventFactory.onPreServerTick / EventHooks.fireServerTickPre.
            new Pair(
                    NEOFORGE + "tick.ServerTickEvent$Pre",
                    FORGE + "TickEvent$ServerTickEvent$Pre",
                    List.of(new TimeLeft("hasTime"), new Getter("getServer"))),
            // MinecraftServer.tickServer: onPostServerTick / fireServerTickPost.
            new Pair(
                    NEOFORGE + "tick.ServerTickEvent$Post",
                    FORGE + "TickEvent$ServerTickEvent$Post",
                    List.of(new TimeLeft("hasTime"), new Getter("getServer"))),
            // MinecraftServer.tickChildren and Minecraft.tick: onPreLevelTick / fireLevelTickPre.
            new Pair(
                    NEOFORGE + "tick.LevelTickEvent$Pre",
                    FORGE + "TickEvent$LevelTickEvent$Pre",
                    List.of(new Side(), new Getter("getLevel"), new TimeLeft("hasTime"))),
            // MinecraftServer.tickChildren and Minecraft.tick: onPostLevelTick / fireLevelTickPost.
            new Pair(
                    NEOFORGE + "tick.LevelTickEvent$Post",
                    FORGE + "TickEvent$LevelTickEvent$Post",
                    List.of(new Side(), new Getter("getLevel"), new TimeLeft("hasTime"))),
            // Commands.<init>: ForgeEventFactory.onCommandRegister / EventHooks.onCommandRegister.
            new Pair(
                    NEOFORGE + "RegisterCommandsEvent",
                    FORGE + "RegisterCommandsEvent",
                    List.of(
                            new Getter("getDispatcher"),
                            new Getter("getCommandSelection"),
                            new Getter("getBuildContext"))),
            // DedicatedServer.initServer and IntegratedServer.initServer: ServerLifecycleHooks.handleServerStarting in
            // both (NeoForge's GameTestServer.initServer too).
            new Pair(
                    NEOFORGE + "server.ServerStartingEvent",
                    FORGE + "server.ServerStartingEvent",
                    List.of(new Getter("getServer"))),
            // MinecraftServer.runServer: ServerLifecycleHooks.handleServerStarted in both.
            new Pair(
                    NEOFORGE + "server.ServerStartedEvent",
                    FORGE + "server.ServerStartedEvent",
                    List.of(new Getter("getServer"))),
            // MinecraftServer.runServer: ServerLifecycleHooks.handleServerStopping in both.
            new Pair(
                    NEOFORGE + "server.ServerStoppingEvent",
                    FORGE + "server.ServerStoppingEvent",
                    List.of(new Getter("getServer"))),
            // MinecraftServer.runServer: ServerLifecycleHooks.handleServerStopped in both.
            new Pair(
                    NEOFORGE + "server.ServerStoppedEvent",
                    FORGE + "server.ServerStoppedEvent",
                    List.of(new Getter("getServer"))),
            // PersistentEntitySectionManager.addEntity, ServerLevel.addPlayer, ClientLevel.addEntity: Forge through
            // ForgeEventFactory.onEntityJoinLevel, NeoForge directly; a cancelled event keeps the entity out in both.
            new Pair(
                    NEOFORGE + "entity.EntityJoinLevelEvent",
                    FORGE + "entity.EntityJoinLevelEvent",
                    List.of(new Getter("getEntity"), new Getter("getLevel"), new Getter("loadedFromDisk"))),
            // Player.drop: ForgeHooks.onPlayerTossEvent / CommonHooks.onPlayerTossEvent, the same code around the post;
            // a
            // cancelled event keeps the item out of the world in both (javap, 26.2 universal jars, 2026-12-06).
            new Pair(
                    NEOFORGE + "entity.item.ItemTossEvent",
                    FORGE + "entity.item.ItemTossEvent",
                    List.of(new Getter("getEntity"), new Getter("getPlayer"))),
            // The pairs below were compared on the 26.2 patched client jars, as above (2026-11-22).
            // PlayerList.placeNewPlayer: ForgeEventFactory.firePlayerLoggedIn / EventHooks.firePlayerLoggedIn.
            new Pair(
                    NEOFORGE + "entity.player.PlayerEvent$PlayerLoggedInEvent",
                    FORGE + "entity.player.PlayerEvent$PlayerLoggedInEvent",
                    List.of(new Getter("getEntity"))),
            // PlayerList.remove: firePlayerLoggedOut in both.
            new Pair(
                    NEOFORGE + "entity.player.PlayerEvent$PlayerLoggedOutEvent",
                    FORGE + "entity.player.PlayerEvent$PlayerLoggedOutEvent",
                    List.of(new Getter("getEntity"))),
            // PlayerList.respawn: firePlayerRespawnEvent in both.
            new Pair(
                    NEOFORGE + "entity.player.PlayerEvent$PlayerRespawnEvent",
                    FORGE + "entity.player.PlayerEvent$PlayerRespawnEvent",
                    List.of(new Getter("getEntity"), new Getter("isEndConquered"))),
            // ServerPlayer.teleport: ForgeEventFactory.onPlayerChangedDimension /
            // EventHooks.firePlayerChangedDimensionEvent.
            new Pair(
                    NEOFORGE + "entity.player.PlayerEvent$PlayerChangedDimensionEvent",
                    FORGE + "entity.player.PlayerEvent$PlayerChangedDimensionEvent",
                    List.of(new Getter("getEntity"), new Getter("getFrom"), new Getter("getTo"))),
            // Player.tick: ForgeEventFactory.onPlayerPreTick / EventHooks.firePlayerTickPre. A player ticks on the
            // thread of its level, so the side agrees as for the level ticks.
            new Pair(
                    NEOFORGE + "tick.PlayerTickEvent$Pre",
                    FORGE + "TickEvent$PlayerTickEvent$Pre",
                    List.of(new Getter("getEntity"), new Side())),
            // Player.tick: onPlayerPostTick / firePlayerTickPost.
            new Pair(
                    NEOFORGE + "tick.PlayerTickEvent$Post",
                    FORGE + "TickEvent$PlayerTickEvent$Post",
                    List.of(new Getter("getEntity"), new Side())),
            // Minecraft.tick: ForgeEventFactory.onPreClientTick / ClientHooks.fireClientTickPre. NeoForge posts both
            // client
            // tick events only once the game has loaded (Minecraft.gameLoadFinished), Forge on every tick: Forge mods
            // get no client ticks while the game loads.
            new Pair(
                    NEOFORGE_CLIENT + "ClientTickEvent$Pre",
                    FORGE + "TickEvent$ClientTickEvent$Pre",
                    List.of(),
                    Where.CLIENT),
            // Minecraft.tick: onPostClientTick / fireClientTickPost.
            new Pair(
                    NEOFORGE_CLIENT + "ClientTickEvent$Post",
                    FORGE + "TickEvent$ClientTickEvent$Post",
                    List.of(),
                    Where.CLIENT),
            // Minecraft.renderFrame: ForgeEventFactoryClient.onRenderTickStart / ClientHooks.fireRenderFramePre.
            new Pair(
                    NEOFORGE_CLIENT + "RenderFrameEvent$Pre",
                    FORGE + "TickEvent$RenderTickEvent$Pre",
                    List.of(new Getter("getPartialTick")),
                    Where.CLIENT),
            // Minecraft.renderFrame: onRenderTickEnd / fireRenderFramePost.
            new Pair(
                    NEOFORGE_CLIENT + "RenderFrameEvent$Post",
                    FORGE + "TickEvent$RenderTickEvent$Post",
                    List.of(new Getter("getPartialTick")),
                    Where.CLIENT),
            // The pairs below were compared on the 26.2 patched client jars, as above (2026-11-22, F-N6); their event
            // shapes are the same on the five 26.x releases.
            // DedicatedServer, IntegratedServer and GameTestServer.initServer:
            // ServerLifecycleHooks.handleServerAboutToStart
            // in both. Forge loads the server configs just before it (the host's ForgeConfigs too).
            new Pair(
                    NEOFORGE + "server.ServerAboutToStartEvent",
                    FORGE + "server.ServerAboutToStartEvent",
                    List.of(new Getter("getServer"))),
            // MinecraftServer.createLevels and ClientLevel.<init>: ForgeEventFactory.onLevelLoad / NeoForge directly.
            new Pair(
                    NEOFORGE + "level.LevelEvent$Load",
                    FORGE + "level.LevelEvent$Load",
                    List.of(new Getter("getLevel"))),
            // MinecraftServer.stopServer, Minecraft.setLevel and Minecraft.disconnect: ForgeEventFactory.onLevelUnload
            // /
            // NeoForge directly; NeoForge also posts it from Minecraft.clearClientLevel, where Forge does not.
            new Pair(
                    NEOFORGE + "level.LevelEvent$Unload",
                    FORGE + "level.LevelEvent$Unload",
                    List.of(new Getter("getLevel"))),
            // ServerPlayer.restoreFrom: ForgeEventFactory.onPlayerClone / EventHooks.onPlayerClone.
            new Pair(
                    NEOFORGE + "entity.player.PlayerEvent$Clone",
                    FORGE + "entity.player.PlayerEvent$Clone",
                    List.of(new Getter("getEntity"), new Getter("getOriginal"), new Getter("isWasDeath"))),
            // The pairs below were compared on the 26.2 patched client jars, as above, and the hooks' bodies on the
            // universal jars (2026-11-22, F-N6): both build their event from the same arguments.
            // ClientPacketListener.handleLogin: ForgeEventFactoryClient.firePlayerLogin / ClientHooks.firePlayerLogin.
            new Pair(
                    NEOFORGE_CLIENT + "ClientPlayerNetworkEvent$LoggingIn",
                    FORGE_CLIENT + "ClientPlayerNetworkEvent$LoggingIn",
                    List.of(new Getter("getMultiPlayerGameMode"), new Getter("getPlayer"), new Getter("getConnection")),
                    Where.CLIENT),
            // Minecraft.disconnect: firePlayerLogout in both; the game mode, player and connection may be null.
            new Pair(
                    NEOFORGE_CLIENT + "ClientPlayerNetworkEvent$LoggingOut",
                    FORGE_CLIENT + "ClientPlayerNetworkEvent$LoggingOut",
                    List.of(new Getter("getMultiPlayerGameMode"), new Getter("getPlayer"), new Getter("getConnection")),
                    Where.CLIENT),
            // ClientPacketListener.handleRespawn: firePlayerRespawn in both.
            new Pair(
                    NEOFORGE_CLIENT + "ClientPlayerNetworkEvent$Clone",
                    FORGE_CLIENT + "ClientPlayerNetworkEvent$Clone",
                    List.of(
                            new Getter("getMultiPlayerGameMode"),
                            new Getter("getOldPlayer"),
                            new Getter("getNewPlayer"),
                            new Getter("getConnection")),
                    Where.CLIENT),
            // ADR-0051 61. ServerPlayerGameMode.useItemOn and MultiPlayerGameMode.performUseItemOn: Forge builds and
            // posts
            // its event in the method, NeoForge through CommonHooks.onRightClickBlock, from the same arguments. A
            // cancelled event returns its cancellation result in both, and both games read the block and item use the
            // same way, Forge's ALLOW and DENY where NeoForge reads TRUE and FALSE (javap, 26.3 patched server and
            // client
            // jars, Forge 26.3-66.1.0 and NeoForge 26.3.0.98, 2026-12-07; the events have the same members on 26.1 to
            // 26.3). Forge's listeners set those three values on Forge's event, so they are written back.
            new Pair(
                    NEOFORGE + "entity.player.PlayerInteractEvent$RightClickBlock",
                    FORGE + "entity.player.PlayerInteractEvent$RightClickBlock",
                    List.of(
                            new Getter("getEntity"),
                            new Getter("getHand"),
                            new Getter("getPos"),
                            new Getter("getHitVec")),
                    Where.ANY,
                    List.of(
                            new ValueWrittenBack("getCancellationResult", "setCancellationResult"),
                            new ResultWrittenBack("getUseBlock", "setUseBlock"),
                            new ResultWrittenBack("getUseItem", "setUseItem"))));

    /**
     * A Forge game event whose constructor is not the same on every Forge release (ADR-0051 25): it is passed on with
     * the first of {@code shapes} that holds for the NeoForge and Forge release of the game; when none holds, only the
     * Forge mods that name {@code forge} are left out, not every Forge mod as for {@link #GAME_EVENTS}.
     */
    public record Shaped(String forge, List<Pair> shapes) {
        public Shaped {
            Objects.requireNonNull(forge, "forge");
            shapes = List.copyOf(shapes);
            if (shapes.isEmpty()
                    || shapes.stream().anyMatch(shape -> !shape.forge().equals(forge))) {
                throw new IllegalArgumentException("every shape must pass on " + forge);
            }
        }
    }

    private static final String ITEM_TOOLTIP = FORGE + "entity.player.ItemTooltipEvent";

    private static final String SCREEN = "ScreenEvent$";
    private static final List<Argument> MOUSE_BUTTON = List.of(
            new Getter("getScreen"),
            new Getter("getMouseX"),
            new Getter("getMouseY"),
            new Getter("getMouseButtonEvent"));
    private static final List<Argument> MOUSE_RELEASE =
            List.of(new Getter("getScreen"), new Getter("getMouseX"), new Getter("getMouseY"), new Getter("getButton"));
    private static final List<Argument> MOUSE_DRAG = List.of(
            new Getter("getScreen"),
            new Getter("getMouseX"),
            new Getter("getMouseY"),
            new Getter("getMouseButton"),
            new Getter("getDragX"),
            new Getter("getDragY"));
    private static final List<Argument> MOUSE_SCROLL = List.of(
            new Getter("getScreen"),
            new Getter("getMouseX"),
            new Getter("getMouseY"),
            new Getter("getScrollDeltaX"),
            new Getter("getScrollDeltaY"));
    private static final List<Argument> SCREEN_KEY = List.of(new Getter("getScreen"), new Getter("getKeyEvent"));
    private static final List<Argument> SCREEN_INIT = List.of(
            new Getter("getScreen"),
            new Getter("getListenersList"),
            new ListenerConsumer("addListener"),
            new ListenerConsumer("removeListener"));

    /** A client event of one shape whose Forge and NeoForge class have the same name under their event packages. */
    private static Shaped client(String name, List<Argument> arguments) {
        return new Shaped(
                FORGE_CLIENT + name,
                List.of(new Pair(NEOFORGE_CLIENT + name, FORGE_CLIENT + name, arguments, Where.CLIENT)));
    }

    /**
     * Screen and input events (ADR-0051 29), passed on in a client game. Each is built from getters only and none
     * carries a result back: Forge's {@code MouseButtonPressed$Post} and {@code MouseButtonReleased$Post} take a result
     * holder that NeoForge's events answer with {@code setResult} (ADR-0051 31). {@code Opening} writes the new screen
     * back and {@code Init} passes on the screen's add and remove callbacks (ADR-0051 65).
     *
     * <p>Where they are posted was compared with {@code javap} on the 26.2 patched client jars (Forge {@code 26.2-65.1.5},
     * NeoForge {@code 26.2.0.93}, 2026-11-24): {@code MouseHandler.onButton} (the input event's {@code Pre}, the screen's
     * pressed and released {@code Pre}, the input event's {@code Post}), {@code MouseHandler.onScroll} (the screen's
     * scroll {@code Pre} and {@code Post} around {@code Screen.mouseScrolled}, then the input scroll event), {@code
     * MouseHandler.handleAccumulatedMovement} (drag {@code Pre} before {@code Screen.mouseDragged}), {@code
     * KeyboardHandler.keyPress} (the screen key events, then {@code InputEvent$Key}) and {@code Gui.setScreen} ({@code
     * Closing}). In both games a cancelled {@code Pre} skips the screen's handler and the {@code Post}, and the {@code
     * Post} runs only when the screen did not handle the key. The other releases were checked for the shapes only
     * ({@code ForgeEventPairCheck}), not for where the events are posted.
     */
    private static final List<Shaped> SCREEN_AND_INPUT_EVENTS = List.of(
            client(SCREEN + "MouseButtonPressed$Pre", MOUSE_BUTTON),
            client(SCREEN + "MouseButtonReleased$Pre", MOUSE_RELEASE),
            // ADR-0051 31: with the result Forge's listeners set. NeoForge posts these only when the Pre event was not
            // cancelled, where Forge posts them with handled true; that is the one difference.
            client(
                    SCREEN + "MouseButtonPressed$Post",
                    List.of(
                            new Getter("getScreen"),
                            new Getter("getMouseX"),
                            new Getter("getMouseY"),
                            new Getter("getMouseButtonEvent"),
                            new Getter("wasClickHandled"),
                            new HeldResult("setResult"))),
            client(
                    SCREEN + "MouseButtonReleased$Post",
                    List.of(
                            new Getter("getScreen"),
                            new Getter("getMouseX"),
                            new Getter("getMouseY"),
                            new Getter("getButton"),
                            new Getter("wasReleaseHandled"),
                            new HeldResult("setResult"))),
            client(SCREEN + "MouseDragged$Pre", MOUSE_DRAG),
            client(SCREEN + "MouseScrolled$Pre", MOUSE_SCROLL),
            client(SCREEN + "MouseScrolled$Post", MOUSE_SCROLL),
            client(SCREEN + "KeyPressed$Pre", SCREEN_KEY),
            client(SCREEN + "KeyPressed$Post", SCREEN_KEY),
            client(SCREEN + "KeyReleased$Pre", SCREEN_KEY),
            client(SCREEN + "KeyReleased$Post", SCREEN_KEY),
            client(SCREEN + "Closing", List.of(new Getter("getScreen"))),
            // ADR-0051 65. Gui.setScreen: Forge's ForgeEventFactoryClient.onScreenOpening and NeoForge's own post both
            // build the event from the old and the new screen, keep the old screen when it is cancelled and open the
            // event's new screen otherwise. Forge's hook also keeps the old screen when a listener set the new one to
            // null, so a null cancels NeoForge's event. Screen.init and Screen.rebuildWidgets: both build Init$Pre and
            // Init$Post from the screen, its children and its add and remove callbacks, and skip Screen.init() when
            // Pre is cancelled (Forge still calls setInitialFocus then, NeoForge does not). javap, 26.2 patched client
            // jars (Forge 26.2-65.1.5, NeoForge 26.2.0.93), 2026-12-12; the event shapes are the same on the five 26.x
            // releases.
            new Shaped(
                    FORGE_CLIENT + SCREEN + "Opening",
                    List.of(new Pair(
                            NEOFORGE_CLIENT + SCREEN + "Opening",
                            FORGE_CLIENT + SCREEN + "Opening",
                            List.of(new Getter("getCurrentScreen"), new Getter("getNewScreen")),
                            Where.CLIENT,
                            List.of(new ValueWrittenBack("getNewScreen", "setNewScreen", true))))),
            client(SCREEN + "Init$Pre", SCREEN_INIT),
            client(SCREEN + "Init$Post", SCREEN_INIT),
            client("InputEvent$Key", List.of(new Getter("getKeyEvent"), new Getter("getAction"))),
            client("InputEvent$MouseButton$Pre", List.of(new Getter("getMouseButtonInfo"), new Getter("getAction"))),
            client("InputEvent$MouseButton$Post", List.of(new Getter("getMouseButtonInfo"), new Getter("getAction"))),
            client(
                    "InputEvent$MouseScrollingEvent",
                    List.of(
                            new Getter("getScrollDeltaX"),
                            new Getter("getScrollDeltaY"),
                            new Getter("isLeftDown"),
                            new Getter("isMiddleDown"),
                            new Getter("isRightDown"),
                            new Getter("getMouseX"),
                            new Getter("getMouseY"))));

    /**
     * Client command registration (ADR-0051 49), passed on in a client game: both loaders' {@code
     * ClientCommandHandler.mergeServerCommands} builds its event on a new dispatcher and the command context, called from
     * {@code ClientPacketListener.handleCommands} and from the handler's own login listener (compared with {@code javap}
     * on the 26.2 patched client and universal jars, 2026-11-27). The commands Forge's listeners register go into
     * NeoForge's client dispatcher, which runs them with NeoForge's client command source.
     */
    private static final Shaped CLIENT_COMMANDS =
            client("RegisterClientCommandsEvent", List.of(new Getter("getDispatcher"), new Getter("getBuildContext")));

    /**
     * ADR-0051 66: the tooltip's elements before they are made into components, passed on in a client game. Both
     * loaders' {@code gatherTooltipComponentsFromElements} (Forge's {@code ForgeHooksClient}, NeoForge's {@code
     * ClientHooks}) build the event from the stack, the screen size, the element list and the width the font needs,
     * return no components when it is cancelled, then read the event's element list and {@code getMaxWidth()} the same
     * way ({@code javap}, 26.2 universal jars, Forge {@code 26.2-65.1.5} and NeoForge {@code 26.2.0.93}, 2026-12-12). Forge's
     * listeners get NeoForge's element list itself, so what they add or remove stays; the width they set is written back
     * ({@code int}). The shapes are the same on the five 26.x releases ({@code javap}, 2026-12-12).
     */
    private static final Shaped GATHER_TOOLTIP = new Shaped(
            FORGE_CLIENT + "RenderTooltipEvent$GatherComponents",
            List.of(new Pair(
                    NEOFORGE_CLIENT + "RenderTooltipEvent$GatherComponents",
                    FORGE_CLIENT + "RenderTooltipEvent$GatherComponents",
                    List.of(
                            new Getter("getItemStack"),
                            new Getter("getScreenWidth"),
                            new Getter("getScreenHeight"),
                            new Getter("getTooltipElements"),
                            new Getter("getMaxWidth")),
                    Where.CLIENT,
                    List.of(new ValueWrittenBack("getMaxWidth", "setMaxWidth")))));

    /**
     * The game bus events passed on with the shape their release has, and the screen and input events of ADR-0051 29
     * and the client command registration of ADR-0051 49, whose one shape is checked the same way, so that a release where one does not hold leaves out only the Forge mods
     * that name it. {@code ItemTooltipEvent}: Forge {@code 62.0.9}
     * ({@code 26.1}) and {@code 63.0.2} ({@code 26.1.1}) build it from the stack, player, lines and flag; Forge {@code
     * 64.1.5} ({@code 26.1.2}) and later also from the tooltip context and display, which NeoForge's event has from
     * {@code 26.2.0.93} on. NeoForge {@code 26.1.2.122} has no {@code getDisplay()}, so on {@code 26.1.2} the third
     * shape takes the display from the stack ({@link StackTooltipDisplay}, ADR-0051 55): Forge's patched {@code
     * ItemStack.getTooltipLines} passes {@code onItemTooltip} the local it read with {@code getOrDefault(TOOLTIP_DISPLAY,
     * DEFAULT)} at its start and never changes ({@code javap}, Forge {@code 26.2} patched client jar, and the Minecraft
     * {@code 26.1.2} client jar reads it the same way, 2026-12-06). The shapes are tried in order, by the check and the
     * host alike, so {@code 26.2} and {@code 26.3}, where the third holds too, keep NeoForge's display. Both games build
     * their event in {@code ItemStack.getTooltipLines} on either side (Forge {@code 26.1} patched client jar, NeoForge
     * {@code 26.1.1.15-beta} and {@code 26.2.0.93} patched server jars, 2026-11-24), and NeoForge's listeners get the
     * same list as Forge's.
     */
    public static final List<Shaped> RELEASE_EVENTS;

    private static final Shaped TOOLTIP = new Shaped(
            ITEM_TOOLTIP,
            List.of(
                    new Pair(
                            NEOFORGE + "entity.player.ItemTooltipEvent",
                            ITEM_TOOLTIP,
                            List.of(
                                    new Getter("getItemStack"),
                                    new Getter("getEntity"),
                                    new Getter("getToolTip"),
                                    new Getter("getFlags"))),
                    new Pair(
                            NEOFORGE + "entity.player.ItemTooltipEvent",
                            ITEM_TOOLTIP,
                            List.of(
                                    new Getter("getItemStack"),
                                    new Getter("getEntity"),
                                    new Getter("getToolTip"),
                                    new Getter("getFlags"),
                                    new Getter("getContext"),
                                    new Getter("getDisplay"))),
                    new Pair(
                            NEOFORGE + "entity.player.ItemTooltipEvent",
                            ITEM_TOOLTIP,
                            List.of(
                                    new Getter("getItemStack"),
                                    new Getter("getEntity"),
                                    new Getter("getToolTip"),
                                    new Getter("getFlags"),
                                    new Getter("getContext"),
                                    new StackTooltipDisplay("getItemStack")))));

    /**
     * ADR-0051 62: Forge's {@code TagsUpdatedEvent}, posted by Forge only from {@code ClientPacketListener.handleUpdateTags}
     * as {@code (registries, true, connection.isMemoryConnection())}; Forge {@code 26.3-66.1.0} posts no server data load
     * cause. NeoForge posts its {@code ClientPacketReceived} there with {@code isMemoryConnection()}, and its {@code
     * shouldUpdateStaticData()} is that flag negated ({@code javap}, 26.3 patched client jars and NeoForge {@code
     * 26.1.2.122} and {@code 26.3.0.98}, 2026-12-07). NeoForge also posts it when the configuration phase ends ({@code
     * ClientConfigurationPacketListenerImpl}), where Forge does not, so Forge's listeners get the tags of a join once more
     * than under Forge. NeoForge's {@code ServerDataLoad} is not passed on. NeoForge {@code 26.1.0.19-beta} and {@code
     * 26.1.1.15-beta} post one class with a cause instead (ADR-0051 163): the second shape passes on those whose cause
     * is the client's packet, where the lookup provider is the client's {@code RegistryAccess}.
     */
    private static final Shaped TAGS_UPDATED = new Shaped(
            FORGE + "TagsUpdatedEvent",
            List.of(
                    new Pair(
                            NEOFORGE + "TagsUpdatedEvent$ClientPacketReceived",
                            FORGE + "TagsUpdatedEvent",
                            List.of(
                                    new Getter("getRegistries"),
                                    new Constant(true),
                                    new Negated("shouldUpdateStaticData")),
                            Where.CLIENT),
                    new Pair(
                            NEOFORGE + "TagsUpdatedEvent",
                            FORGE + "TagsUpdatedEvent",
                            List.of(
                                    new Narrowed("getLookupProvider", "net.minecraft.core.RegistryAccess"),
                                    new Constant(true),
                                    new Negated("shouldUpdateStaticData")),
                            Where.CLIENT,
                            List.of(),
                            Optional.of(new OnlyWhen("getUpdateCause", "CLIENT_PACKET_RECEIVED")))));

    private static final List<Argument> SCREEN_RENDER = List.of(
            new Getter("getScreen"),
            new Getter("getGuiGraphics"),
            new Getter("getMouseX"),
            new Getter("getMouseY"),
            new Getter("getPartialTick"));

    /**
     * ADR-0051 74: screen drawing, crafting and chat events, passed on as the events above ({@code javap}, Forge {@code
     * 26.2-65.1.9} and NeoForge {@code 26.2.0.95} universal and patched client jars, 2026-12-18).
     *
     * <ul>
     *   <li>{@code ScreenEvent$Render$Pre} and {@code $Post}: Forge's {@code ForgeLayerInstance.drawScreenInternal} and
     *       NeoForge's {@code ClientHooks.drawScreen} both post {@code Pre}, draw the screen ({@code
     *       extractRenderStateWithTooltipAndSubtitles}) only when it was not cancelled, then post {@code Post}.
     *   <li>{@code PlayerEvent$ItemCraftedEvent}: both games post it from {@code ResultSlot} through {@code
     *       firePlayerCraftingEvent(Player, ItemStack, Container)}, which builds the event from its three arguments.
     *   <li>{@code ClientChatReceivedEvent} and its {@code $Player}: both {@code ChatListener}s call {@code
     *       onClientChat} and {@code onClientPlayerChat}, which build the event, answer {@code null} when it is
     *       cancelled and its message otherwise. Forge's system messages are its {@code SystemMessageReceivedEvent},
     *       NeoForge's {@code ClientChatReceivedEvent$System}; NeoForge also posts that for an overlay message ({@code
     *       ChatListener.handleOverlay}), where Forge posts nothing. A NeoForge event is passed on only by the pair of its
     *       most specific class, so a player message is not passed on as Forge's base event too ({@code
     *       ForgeGameEvents}).
     *   <li>{@code ClientChatEvent}: both {@code onClientSendMessage} build it from the message, send nothing when it is
     *       cancelled and its message otherwise. Forge's event is built from NeoForge's current message.
     * </ul>
     */
    private static final List<Shaped> DRAWING_CRAFTING_AND_CHAT = List.of(
            client(SCREEN + "Render$Pre", SCREEN_RENDER),
            client(SCREEN + "Render$Post", SCREEN_RENDER),
            new Shaped(
                    FORGE + "entity.player.PlayerEvent$ItemCraftedEvent",
                    List.of(new Pair(
                            NEOFORGE + "entity.player.PlayerEvent$ItemCraftedEvent",
                            FORGE + "entity.player.PlayerEvent$ItemCraftedEvent",
                            List.of(new Getter("getEntity"), new Getter("getCrafting"), new Getter("getInventory"))))),
            new Shaped(
                    FORGE_CLIENT + "ClientChatReceivedEvent",
                    List.of(new Pair(
                            NEOFORGE_CLIENT + "ClientChatReceivedEvent",
                            FORGE_CLIENT + "ClientChatReceivedEvent",
                            List.of(new Getter("getBoundChatType"), new Getter("getMessage"), new Getter("getSender")),
                            Where.CLIENT,
                            List.of(new ValueWrittenBack("getMessage", "setMessage"))))),
            new Shaped(
                    FORGE_CLIENT + "ClientChatReceivedEvent$Player",
                    List.of(new Pair(
                            NEOFORGE_CLIENT + "ClientChatReceivedEvent$Player",
                            FORGE_CLIENT + "ClientChatReceivedEvent$Player",
                            List.of(
                                    new Getter("getBoundChatType"),
                                    new Getter("getMessage"),
                                    new Getter("getPlayerChatMessage"),
                                    new Getter("getSender")),
                            Where.CLIENT,
                            List.of(new ValueWrittenBack("getMessage", "setMessage"))))),
            new Shaped(
                    FORGE_CLIENT + "SystemMessageReceivedEvent",
                    List.of(new Pair(
                            NEOFORGE_CLIENT + "ClientChatReceivedEvent$System",
                            FORGE_CLIENT + "SystemMessageReceivedEvent",
                            List.of(new Getter("getMessage"), new Getter("isOverlay")),
                            Where.CLIENT,
                            List.of(new ValueWrittenBack("getMessage", "setMessage"))))),
            new Shaped(
                    FORGE_CLIENT + "ClientChatEvent",
                    List.of(new Pair(
                            NEOFORGE_CLIENT + "ClientChatEvent",
                            FORGE_CLIENT + "ClientChatEvent",
                            List.of(new Getter("getMessage")),
                            Where.CLIENT,
                            List.of(new ValueWrittenBack("getMessage", "setMessage"))))));

    /**
     * ADR-0051 77: the finished texture atlas and model bake, and the boss bars ({@code javap}, Forge {@code
     * 26.2-65.1.9}, NeoForge {@code 26.2.0.95}).
     *
     * <ul>
     *   <li>{@code TextureStitchEvent$Post}: Forge's {@code ForgeHooksClient.onTextureStitchedPost} and NeoForge's {@code
     *       ClientHooks.onTextureAtlasStitched} post the atlas, NeoForge's to the mod buses.
     *   <li>{@code ModelEvent$BakingCompleted}: both {@code onModelBake} hooks, NeoForge's to the mod buses with the
     *       baking result too, which Forge's event does not have.
     *   <li>{@code CustomizeGuiOverlayEvent$BossEventProgress}: both {@code onCustomizeBossEventProgress} hooks build it
     *       from the same values and read the increment back; Forge's takes the partial tick instead of the tracker.
     * </ul>
     */
    private static final List<Shaped> ATLAS_MODEL_AND_BOSS_BAR = List.of(
            new Shaped(
                    FORGE_CLIENT + "TextureStitchEvent$Post",
                    List.of(new Pair(
                            NEOFORGE_CLIENT + "TextureAtlasStitchedEvent",
                            FORGE_CLIENT + "TextureStitchEvent$Post",
                            List.of(new Getter("getAtlas")),
                            Where.CLIENT_MOD_BUS))),
            new Shaped(
                    FORGE_CLIENT + "ModelEvent$BakingCompleted",
                    List.of(new Pair(
                            NEOFORGE_CLIENT + "ModelEvent$BakingCompleted",
                            FORGE_CLIENT + "ModelEvent$BakingCompleted",
                            List.of(new Getter("getModelManager"), new Getter("getModelBakery")),
                            Where.CLIENT_MOD_BUS))),
            new Shaped(
                    FORGE_CLIENT + "CustomizeGuiOverlayEvent$BossEventProgress",
                    List.of(new Pair(
                            NEOFORGE_CLIENT + "CustomizeGuiOverlayEvent$BossEventProgress",
                            FORGE_CLIENT + "CustomizeGuiOverlayEvent$BossEventProgress",
                            List.of(
                                    new Getter("getWindow"),
                                    new Getter("getGuiGraphics"),
                                    new PartialTick("getPartialTick"),
                                    new Getter("getBossEvent"),
                                    new Getter("getX"),
                                    new Getter("getY"),
                                    new Getter("getIncrement")),
                            Where.CLIENT,
                            List.of(new ValueWrittenBack("getIncrement", "setIncrement"))))));

    /**
     * ADR-0051 78: a player's permission level is about to change. Both games post it with the server player and the new
     * and old permissions, and keep the old ones when it is cancelled ({@code javap}, 26.2 universal jars).
     */
    private static final Shaped PERMISSIONS_CHANGED = new Shaped(
            FORGE + "entity.player.PermissionsChangedEvent",
            List.of(new Pair(
                    NEOFORGE + "entity.player.PermissionsChangedEvent",
                    FORGE + "entity.player.PermissionsChangedEvent",
                    List.of(
                            new Narrowed("getEntity", "net.minecraft.server.level.ServerPlayer"),
                            new Getter("getNewLevel"),
                            new Getter("getOldLevel")))));

    /** A game event of one shape, its names under the event packages, passed on in every game. */
    private static Shaped common(String neoForge, String forge, List<Argument> arguments, List<WriteBack> writeBacks) {
        return new Shaped(
                FORGE + forge, List.of(new Pair(NEOFORGE + neoForge, FORGE + forge, arguments, Where.ANY, writeBacks)));
    }

    /**
     * ADR-0051 169: the events Balm listens to whose Forge event is built from NeoForge's getters alone ({@code javap},
     * Forge {@code 26.3-66.1.13}, {@code 26.2-65.1.10} and {@code 26.1.2-64.1.8}, NeoForge {@code 26.3.0.119}, {@code
     * 26.2.0.95} and {@code 26.1.2.130}). NeoForge 26.3 has no furnace fuel event, so that pair does not fit there.
     */
    private static final List<Shaped> ENTITY_AND_SCREEN = List.of(
            common(
                    "CommandEvent",
                    "CommandEvent",
                    List.of(new Getter("getParseResults")),
                    List.of(
                            new ValueWrittenBack("getParseResults", "setParseResults"),
                            new ValueWrittenBack("getException", "setException"))),
            common(
                    "entity.EntityTravelToDimensionEvent",
                    "entity.EntityTravelToDimensionEvent",
                    List.of(new Getter("getEntity"), new Getter("getDimension")),
                    List.of()),
            common(
                    "entity.living.LivingHealEvent",
                    "entity.living.LivingHealEvent",
                    List.of(new Getter("getEntity"), new Getter("getAmount")),
                    List.of(new ValueWrittenBack("getAmount", "setAmount"))),
            common(
                    "entity.living.MobEffectEvent$Added",
                    "entity.living.MobEffectEvent$Added",
                    List.of(
                            new Getter("getEntity"),
                            new Getter("getOldEffectInstance"),
                            new Getter("getEffectInstance"),
                            new Getter("getEffectSource")),
                    List.of()),
            common(
                    "entity.living.MobEffectEvent$Expired",
                    "entity.living.MobEffectEvent$Expired",
                    List.of(new Getter("getEntity"), new Getter("getEffectInstance")),
                    List.of()),
            common(
                    "entity.player.PlayerContainerEvent$Open",
                    "entity.player.PlayerContainerEvent$Open",
                    List.of(new Getter("getEntity"), new Getter("getContainer")),
                    List.of()),
            common(
                    "level.ChunkWatchEvent$UnWatch",
                    "level.ChunkWatchEvent$UnWatch",
                    List.of(new Getter("getPlayer"), new Getter("getPos"), new Getter("getLevel")),
                    List.of()),
            common(
                    "furnace.FurnaceFuelBurnTimeEvent",
                    "furnace.FurnaceFuelBurnTimeEvent",
                    List.of(new Getter("getItemStack"), new Getter("getBurnTime"), new Getter("getRecipeType")),
                    List.of(new ValueWrittenBack("getBurnTime", "setBurnTime"))),
            new Shaped(
                    FORGE_CLIENT + "ComputeFovModifierEvent",
                    List.of(new Pair(
                            NEOFORGE_CLIENT + "ComputeFovModifierEvent",
                            FORGE_CLIENT + "ComputeFovModifierEvent",
                            List.of(new Getter("getPlayer"), new Getter("getFovModifier"), new Getter("getFovScale")),
                            Where.CLIENT,
                            List.of(new ValueWrittenBack("getNewFovModifier", "setNewFovModifier"))))),
            new Shaped(
                    FORGE_CLIENT + SCREEN + "BackgroundRendered",
                    List.of(new Pair(
                            NEOFORGE_CLIENT + SCREEN + "Render$Background",
                            FORGE_CLIENT + SCREEN + "BackgroundRendered",
                            List.of(new Getter("getScreen"), new Getter("getGuiGraphics")),
                            Where.CLIENT))),
            client(
                    SCREEN + "MouseDragged$Post",
                    List.of(
                            new Getter("getScreen"),
                            new Getter("getMouseX"),
                            new Getter("getMouseY"),
                            new Getter("getMouseButton"),
                            new Getter("getDragX"),
                            new Getter("getDragY"))));

    /**
     * ADR-0051 80: entity, player, block, chunk and held item events whose Forge event is built from NeoForge's getters
     * alone ({@code javap}, Forge {@code 26.2-65.1.9}, NeoForge {@code 26.2.0.95}). Every named subclass of Forge's
     * {@code EntityTeleportEvent} is here, so a listener of the base event misses none. Forge's chorus fruit event is
     * NeoForge's item consumption event.
     */
    private static final List<Shaped> WORLD_AND_ENTITY = List.of(
            common(
                    "entity.living.LivingDeathEvent",
                    "entity.living.LivingDeathEvent",
                    List.of(new Getter("getEntity"), new Getter("getSource")),
                    List.of()),
            common(
                    "entity.player.AttackEntityEvent",
                    "entity.player.AttackEntityEvent",
                    List.of(new Getter("getEntity"), new Getter("getTarget")),
                    List.of()),
            common(
                    "entity.player.PlayerEvent$StartTracking",
                    "entity.player.PlayerEvent$StartTracking",
                    List.of(new Getter("getEntity"), new Getter("getTarget")),
                    List.of()),
            common(
                    "entity.player.PlayerInteractEvent$RightClickItem",
                    "entity.player.PlayerInteractEvent$RightClickItem",
                    List.of(new Getter("getEntity"), new Getter("getHand")),
                    List.of(new ValueWrittenBack("getCancellationResult", "setCancellationResult"))),
            common(
                    "entity.living.LivingEntityUseItemEvent$Stop",
                    "entity.living.LivingEntityUseItemEvent$Stop",
                    List.of(new Getter("getEntity"), new Getter("getItem"), new Getter("getDuration")),
                    List.of(new ValueWrittenBack("getDuration", "setDuration"))),
            common(
                    "entity.living.LivingEntityUseItemEvent$Tick",
                    "entity.living.LivingEntityUseItemEvent$Tick",
                    List.of(new Getter("getEntity"), new Getter("getItem"), new Getter("getDuration")),
                    List.of(new ValueWrittenBack("getDuration", "setDuration"))),
            common(
                    "entity.EntityLeaveLevelEvent",
                    "entity.EntityLeaveLevelEvent",
                    List.of(new Getter("getEntity"), new Getter("getLevel")),
                    List.of()),
            common(
                    "entity.EntityEvent$EnteringSection",
                    "entity.EntityEvent$EnteringSection",
                    List.of(new Getter("getEntity"), new Getter("getPackedOldPos"), new Getter("getPackedNewPos")),
                    List.of()),
            common(
                    "entity.EntityTeleportEvent$EnderEntity",
                    "entity.EntityTeleportEvent$EnderEntity",
                    List.of(
                            new Getter("getEntityLiving"),
                            new Getter("getTargetX"),
                            new Getter("getTargetY"),
                            new Getter("getTargetZ")),
                    List.of(
                            new ValueWrittenBack("getTargetX", "setTargetX"),
                            new ValueWrittenBack("getTargetY", "setTargetY"),
                            new ValueWrittenBack("getTargetZ", "setTargetZ"))),
            common(
                    "entity.EntityTeleportEvent$ItemConsumption",
                    "entity.EntityTeleportEvent$ChorusFruit",
                    List.of(
                            new Getter("getEntityLiving"),
                            new Getter("getTargetX"),
                            new Getter("getTargetY"),
                            new Getter("getTargetZ")),
                    List.of(
                            new ValueWrittenBack("getTargetX", "setTargetX"),
                            new ValueWrittenBack("getTargetY", "setTargetY"),
                            new ValueWrittenBack("getTargetZ", "setTargetZ"))),
            common(
                    "entity.EntityTeleportEvent$EnderPearl",
                    "entity.EntityTeleportEvent$EnderPearl",
                    List.of(
                            new Getter("getPlayer"),
                            new Getter("getTargetX"),
                            new Getter("getTargetY"),
                            new Getter("getTargetZ"),
                            new Getter("getPearlEntity"),
                            new Getter("getAttackDamage"),
                            new Getter("getHitResult")),
                    List.of(
                            new ValueWrittenBack("getTargetX", "setTargetX"),
                            new ValueWrittenBack("getTargetY", "setTargetY"),
                            new ValueWrittenBack("getTargetZ", "setTargetZ"),
                            new ValueWrittenBack("getAttackDamage", "setAttackDamage"))),
            common(
                    "entity.EntityTeleportEvent$TeleportCommand",
                    "entity.EntityTeleportEvent$TeleportCommand",
                    List.of(
                            new Getter("getEntity"),
                            new Getter("getTargetX"),
                            new Getter("getTargetY"),
                            new Getter("getTargetZ")),
                    List.of(
                            new ValueWrittenBack("getTargetX", "setTargetX"),
                            new ValueWrittenBack("getTargetY", "setTargetY"),
                            new ValueWrittenBack("getTargetZ", "setTargetZ"))),
            common(
                    "entity.EntityTeleportEvent$SpreadPlayersCommand",
                    "entity.EntityTeleportEvent$SpreadPlayersCommand",
                    List.of(
                            new Getter("getEntity"),
                            new Getter("getTargetX"),
                            new Getter("getTargetY"),
                            new Getter("getTargetZ")),
                    List.of(
                            new ValueWrittenBack("getTargetX", "setTargetX"),
                            new ValueWrittenBack("getTargetY", "setTargetY"),
                            new ValueWrittenBack("getTargetZ", "setTargetZ"))),
            common(
                    "level.BlockEvent$FarmlandTrampleEvent",
                    "level.BlockEvent$FarmlandTrampleEvent",
                    List.of(
                            new Getter("getLevel"),
                            new Getter("getPos"),
                            new Getter("getState"),
                            new Getter("getFallDistance"),
                            new Getter("getEntity")),
                    List.of()),
            common(
                    "level.BlockEvent$FluidPlaceBlockEvent",
                    "level.BlockEvent$FluidPlaceBlockEvent",
                    List.of(
                            new Getter("getLevel"),
                            new Getter("getPos"),
                            new Getter("getLiquidPos"),
                            new Getter("getNewState")),
                    List.of(new ValueWrittenBack("getNewState", "setNewState"))),
            common(
                    "level.BlockEvent$NeighborNotifyEvent",
                    "level.BlockEvent$NeighborNotifyEvent",
                    List.of(
                            new Getter("getLevel"),
                            new Getter("getPos"),
                            new Getter("getState"),
                            new Getter("getNotifiedSides"),
                            new Getter("getForceRedstoneUpdate")),
                    List.of()),
            common(
                    "level.BlockEvent$PortalSpawnEvent",
                    "level.BlockEvent$PortalSpawnEvent",
                    List.of(
                            new Getter("getLevel"),
                            new Getter("getPos"),
                            new Getter("getState"),
                            new Getter("getPortalSize")),
                    List.of()),
            common(
                    "level.ChunkEvent$Load",
                    "level.ChunkEvent$Load",
                    List.of(new Getter("getChunk"), new Getter("isNewChunk")),
                    List.of()),
            common("level.ChunkEvent$Unload", "level.ChunkEvent$Unload", List.of(new Getter("getChunk")), List.of()),
            common(
                    "level.ChunkWatchEvent$Watch",
                    "level.ChunkWatchEvent$Watch",
                    List.of(new Getter("getPlayer"), new Getter("getChunk"), new Getter("getLevel")),
                    List.of()),
            common(
                    "level.ExplosionEvent$Detonate",
                    "level.ExplosionEvent$Detonate",
                    List.of(
                            new Getter("getLevel"),
                            new Narrowed("getExplosion", "net.minecraft.world.level.Explosion"),
                            new Getter("getAffectedBlocks"),
                            new Getter("getAffectedEntities")),
                    List.of()),
            common(
                    "OnDatapackSyncEvent",
                    "OnDatapackSyncEvent",
                    List.of(new Getter("getPlayerList"), new Getter("getPlayer")),
                    List.of()),
            client(
                    "RenderHandEvent",
                    List.of(
                            new Getter("getHand"),
                            new Getter("getPoseStack"),
                            new Getter("getSubmitNodeCollector"),
                            new Getter("getPackedLight"),
                            new Getter("getPartialTick"),
                            new Getter("getInterpolatedPitch"),
                            new Getter("getSwingProgress"),
                            new Getter("getEquipProgress"),
                            new Getter("getItemStack"))));

    /**
     * ADR-0051 M3: the player's movement input and the camera's angles ({@code javap}, Forge {@code 26.3-66.1.12},
     * NeoForge {@code 26.3.0.119}).
     *
     * <ul>
     *   <li>{@code MovementInputUpdateEvent}: both games post it from {@code LocalPlayer} through their {@code
     *       onMovementInputUpdate} hook, with the player and its input, which listeners change in place.
     *   <li>{@code ViewportEvent$ComputeCameraAngles}: not at the same point. Forge posts it in {@code
     *       GameRenderer.extractCamera}, once the camera is placed, with the camera's own angles; NeoForge in {@code
     *       Camera.alignWithEntity}, before the camera is placed, with the entity's, and not for a rider of a minecart
     *       with the new movement. So a listener does not see the half turn of the front view, and a yaw or pitch it
     *       sets also moves a detached camera. A positive roll turns the other way in NeoForge's {@code
     *       Camera.setRotation}, so its sign is turned both ways.
     * </ul>
     */
    private static final List<Shaped> MOVEMENT_AND_CAMERA = List.of(
            new Shaped(
                    FORGE_CLIENT + "MovementInputUpdateEvent",
                    List.of(new Pair(
                            NEOFORGE_CLIENT + "MovementInputUpdateEvent",
                            FORGE_CLIENT + "MovementInputUpdateEvent",
                            List.of(new Getter("getEntity"), new Getter("getInput")),
                            Where.CLIENT))),
            new Shaped(
                    FORGE_CLIENT + "ViewportEvent$ComputeCameraAngles",
                    List.of(new Pair(
                            NEOFORGE_CLIENT + "ViewportEvent$ComputeCameraAngles",
                            FORGE_CLIENT + "ViewportEvent$ComputeCameraAngles",
                            List.of(
                                    new Getter("getRenderer"),
                                    new Getter("getCamera"),
                                    new AsFloat("getPartialTick"),
                                    new Getter("getYaw"),
                                    new Getter("getPitch"),
                                    new Opposite("getRoll")),
                            Where.CLIENT,
                            List.of(
                                    new ValueWrittenBack("getYaw", "setYaw"),
                                    new ValueWrittenBack("getPitch", "setPitch"),
                                    new OppositeWrittenBack("getRoll", "setRoll"))))));

    static {
        List<Shaped> events = new java.util.ArrayList<>();
        events.add(TOOLTIP);
        events.add(TAGS_UPDATED);
        events.addAll(SCREEN_AND_INPUT_EVENTS);
        events.add(CLIENT_COMMANDS);
        events.add(GATHER_TOOLTIP);
        events.addAll(DRAWING_CRAFTING_AND_CHAT);
        events.addAll(ATLAS_MODEL_AND_BOSS_BAR);
        events.add(PERMISSIONS_CHANGED);
        events.addAll(WORLD_AND_ENTITY);
        events.addAll(ENTITY_AND_SCREEN);
        events.addAll(MOVEMENT_AND_CAMERA);
        RELEASE_EVENTS = List.copyOf(events);
    }

    private ForgeEventPairs() {}
}
