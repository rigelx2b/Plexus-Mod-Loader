package com.example.forgeonneoforgeevents;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.server.players.PlayerList;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.common.util.Result;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.fml.InterModComms;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLConstructModEvent;
import net.minecraftforge.fml.event.lifecycle.FMLDedicatedServerSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.minecraftforge.fml.event.lifecycle.InterModEnqueueEvent;
import net.minecraftforge.fml.event.lifecycle.InterModProcessEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge, F-N3: a Forge mod that listens to the Forge events NeoForge's are passed on as, through each event's
 * own bus, and cancels the join of an entity it tagged.
 */
@Mod(ForgeOnNeoForgeEvents.MOD_ID)
public final class ForgeOnNeoForgeEvents {

    static final String MOD_ID = "forge_on_neoforge_events";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    private static final String CANCELLED_TAG = MOD_ID + "_cancelled";
    private static final String COMMAND = MOD_ID;
    private static final String PLAYER_NAME = "forge_mock";
    // ADR-0051 61: blocks the mock player right-clicks, far from the spawn; on the first Forge's listener cancels the
    // click with a result, on the second it denies the use of the item, the third it leaves alone.
    private static final BlockPos CANCELLED_AT = new BlockPos(100, 120, 100);
    private static final BlockPos ITEM_DENIED_AT = new BlockPos(102, 120, 100);
    private static final BlockPos LEFT_ALONE_AT = new BlockPos(104, 120, 100);

    /** Events logged once each; ticks come every tick. */
    private final Set<String> seen = ConcurrentHashMap.newKeySet();

    private final AtomicInteger queuedRuns = new AtomicInteger();

    public ForgeOnNeoForgeEvents(FMLJavaModLoadingContext context) {
        BusGroup modBus = context.getModBusGroup();
        FMLConstructModEvent.getBus(modBus).addListener(event -> received("FMLConstructModEvent"));
        FMLClientSetupEvent.getBus(modBus).addListener(event -> received("FMLClientSetupEvent"));
        FMLDedicatedServerSetupEvent.getBus(modBus).addListener(event -> received("FMLDedicatedServerSetupEvent"));
        // F-N6: work queued in common setup runs once, after the stage, before load complete.
        FMLCommonSetupEvent.getBus(modBus)
                .addListener(event -> event.enqueueWork(() -> {
                    queuedRuns.incrementAndGet();
                }));
        InterModEnqueueEvent.getBus(modBus)
                .addListener(event ->
                        InterModComms.sendTo("forge_on_neoforge_events", "greeting", () -> "from the enqueue stage"));
        InterModProcessEvent.getBus(modBus)
                .addListener(event -> InterModComms.getMessages("forge_on_neoforge_events")
                        .forEach(message -> received("InterModComms " + message.method() + " "
                                + message.messageSupplier().get())));
        FMLLoadCompleteEvent.getBus(modBus).addListener(event -> {
            received("FMLLoadCompleteEvent");
            received("work queued in common setup ran " + queuedRuns.get() + " time(s)");
        });
        ServerStartingEvent.BUS.addListener(event -> received("ServerStartingEvent"));
        ServerStartedEvent.BUS.addListener(this::serverStarted);
        ServerStoppingEvent.BUS.addListener(event -> received("ServerStoppingEvent"));
        ServerStoppedEvent.BUS.addListener(event -> received("ServerStoppedEvent"));
        TickEvent.ServerTickEvent.Pre.BUS.addListener(event -> received("ServerTickEvent.Pre"));
        TickEvent.ServerTickEvent.Post.BUS.addListener(event -> received("ServerTickEvent.Post"));
        TickEvent.LevelTickEvent.Pre.BUS.addListener(event -> received("LevelTickEvent.Pre on " + event.side()));
        TickEvent.LevelTickEvent.Post.BUS.addListener(event -> received("LevelTickEvent.Post on " + event.side()));
        RegisterCommandsEvent.BUS.addListener(this::registerCommands);
        EntityCapabilities.listen();
        EntityJoinLevelEvent.BUS.addListener((Predicate<EntityJoinLevelEvent>) ForgeOnNeoForgeEvents::cancelTagged);
        PlayerInteractEvent.RightClickBlock.BUS.addListener(
                (Predicate<PlayerInteractEvent.RightClickBlock>) ForgeOnNeoForgeEvents::rightClickBlock);
        PlayerEvent.PlayerLoggedInEvent.BUS.addListener(event -> player("PlayerLoggedInEvent", event.getEntity()));
        PlayerEvent.PlayerLoggedOutEvent.BUS.addListener(event -> player("PlayerLoggedOutEvent", event.getEntity()));
        PlayerEvent.PlayerRespawnEvent.BUS.addListener(
                event -> received("PlayerRespawnEvent (end conquered " + event.isEndConquered() + ")"));
        PlayerEvent.PlayerChangedDimensionEvent.BUS.addListener(event -> received("PlayerChangedDimensionEvent from "
                + event.getFrom().identifier() + " to " + event.getTo().identifier()));
        TickEvent.PlayerTickEvent.Pre.BUS.addListener(event -> received("PlayerTickEvent.Pre on " + event.side()));
        TickEvent.PlayerTickEvent.Post.BUS.addListener(event -> received("PlayerTickEvent.Post on " + event.side()));
        AddReloadListenerEvent.BUS.addListener(this::addReloadListener);
        // F-N6: server about to start, level load and unload, player clone.
        ServerAboutToStartEvent.BUS.addListener(
                event -> received("ServerAboutToStartEvent (server present " + (event.getServer() != null) + ")"));
        LevelEvent.Load.BUS.addListener(
                event -> received("LevelEvent.Load (level present " + (event.getLevel() != null) + ")"));
        LevelEvent.Unload.BUS.addListener(
                event -> received("LevelEvent.Unload (level present " + (event.getLevel() != null) + ")"));
        PlayerEvent.Clone.BUS.addListener(event -> received("PlayerEvent.Clone (was death " + event.isWasDeath()
                + ", original " + event.getOriginal().getGameProfile().name() + ")"));
        // Client only: passed on in a client game. The listeners use no member of the events (whose members name client
        // classes), so the mod links on a dedicated server too.
        TickEvent.ClientTickEvent.Pre.BUS.addListener(event -> received("ClientTickEvent.Pre"));
        TickEvent.ClientTickEvent.Post.BUS.addListener(event -> received("ClientTickEvent.Post"));
        TickEvent.RenderTickEvent.Pre.BUS.addListener(event -> received("RenderTickEvent.Pre"));
        TickEvent.RenderTickEvent.Post.BUS.addListener(event -> received("RenderTickEvent.Post"));
        // F-N6: a null check of the player loads no client class on a dedicated server.
        ClientPlayerNetworkEvent.LoggingIn.BUS.addListener(event ->
                received("ClientPlayerNetworkEvent.LoggingIn (player present " + (event.getPlayer() != null) + ")"));
        ClientPlayerNetworkEvent.LoggingOut.BUS.addListener(event -> received("ClientPlayerNetworkEvent.LoggingOut"));
        ClientPlayerNetworkEvent.Clone.BUS.addListener(event -> received("ClientPlayerNetworkEvent.Clone"));
        LOGGER.info("[{}] constructed", MOD_ID);
    }

    /** A listener that runs when the server reloads its resources, after the vanilla ones. */
    private void addReloadListener(AddReloadListenerEvent event) {
        received("AddReloadListenerEvent");
        event.addListener(new SimplePreparableReloadListener<String>() {
            @Override
            protected String prepare(ResourceManager manager, ProfilerFiller profiler) {
                return "prepared";
            }

            @Override
            protected void apply(String prepared, ResourceManager manager, ProfilerFiller profiler) {
                received("reload listener applied: " + prepared);
            }
        });
    }

    private void player(String event, Player player) {
        received(event + " for " + player.getGameProfile().name());
    }

    private void received(String event) {
        if (seen.add(event)) {
            LOGGER.info("[{}] {} received", MOD_ID, event);
        }
    }

    private void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(COMMAND).executes(context -> 1));
        received("RegisterCommandsEvent");
    }

    /** Returning true cancels the event: the tagged entity does not join its level. */
    private static boolean cancelTagged(EntityJoinLevelEvent event) {
        return event.getEntity().entityTags().contains(CANCELLED_TAG);
    }

    /** Returning true cancels the click; the game then returns the result set here. */
    private static boolean rightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getPos().equals(CANCELLED_AT)) {
            event.setCancellationResult(InteractionResult.FAIL);
            return true;
        }
        if (event.getPos().equals(ITEM_DENIED_AT)) {
            event.setUseItem(Result.DENY);
        }
        return false;
    }

    /**
     * The mock player right-clicks the top of three stone blocks holding stone: the cancelled click returns the result
     * Forge's listener set, the click whose item use it denied places no stone, and the click it left alone does.
     */
    private static void rightClicks(ServerPlayer player, ServerLevel level) {
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE, 64));
        InteractionResult cancelled = rightClick(player, level, CANCELLED_AT);
        rightClick(player, level, ITEM_DENIED_AT);
        rightClick(player, level, LEFT_ALONE_AT);
        LOGGER.info(
                "[{}] RightClickBlock: cancelled click returned FAIL {}, stone placed with the item denied {},"
                        + " left alone {}",
                MOD_ID,
                cancelled == InteractionResult.FAIL,
                level.getBlockState(ITEM_DENIED_AT.above()).is(Blocks.STONE),
                level.getBlockState(LEFT_ALONE_AT.above()).is(Blocks.STONE));
    }

    private static InteractionResult rightClick(ServerPlayer player, ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        return player.gameMode.useItemOn(
                player,
                level,
                player.getMainHandItem(),
                InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos, false));
    }

    private void serverStarted(ServerStartedEvent event) {
        received("ServerStartedEvent");
        MinecraftServer server = event.getServer();
        boolean command = server.getCommands().getDispatcher().getRoot().getChild(COMMAND) != null;
        LOGGER.info("[{}] command /{} registered: {}", MOD_ID, COMMAND, command);
        ServerLevel level = server.overworld();
        ItemEntity tagged = new ItemEntity(level, 0.5, 100, 0.5, new ItemStack(Items.STONE));
        tagged.addTag(CANCELLED_TAG);
        ItemEntity plain = new ItemEntity(level, 0.5, 100, 0.5, new ItemStack(Items.STONE));
        boolean taggedJoined = level.addFreshEntity(tagged);
        boolean plainJoined = level.addFreshEntity(plain);
        capabilities(level, plain);
        plain.discard();
        LOGGER.info("[{}] capability of a removed entity: {}", MOD_ID, EntityCapabilities.read(plain));
        LOGGER.info(
                "[{}] EntityJoinLevelEvent: tagged entity joined {}, untagged entity joined {}",
                MOD_ID,
                taggedJoined,
                plainJoined);
        // Not in a single player game: the client's own player joins it.
        if (!server.isSingleplayer()) {
            playerJourney(server, level);
        }
    }

    /** A Forge capability of an entity, saved and loaded into a second entity (ADR-0051 84). */
    private static void capabilities(ServerLevel level, ItemEntity entity) {
        String first = EntityCapabilities.read(entity);
        EntityCapabilities.write(entity, "kept");
        TagValueOutput saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        entity.saveWithoutId(saved);
        ItemEntity loaded = new ItemEntity(level, 0.5, 100, 0.5, new ItemStack(Items.STONE));
        loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved.buildResult()));
        LOGGER.info(
                "[{}] entity capability: first {}, loaded {}, registered {}",
                MOD_ID,
                first,
                EntityCapabilities.read(loaded),
                EntityCapabilities.registered());
    }

    /**
     * A mock player, made as Mojang's {@code GameTestHelper.makeMockServerPlayerInLevel} makes one, joins (the login
     * event), ticks once (the player tick events), moves to the Nether when the game has it (the dimension change event),
     * respawns and leaves (the respawn and logout events).
     */
    private static void playerJourney(MinecraftServer server, ServerLevel level) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), PLAYER_NAME);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(server, level, profile, cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        PlayerList players = server.getPlayerList();
        players.placeNewPlayer(connection, player, cookie);
        player.doTick();
        rightClicks(player, level);
        ServerLevel nether = server.getLevel(Level.NETHER);
        if (nether == null) {
            LOGGER.info("[{}] this game has no Nether; no dimension change", MOD_ID);
        } else {
            player = player.teleport(new TeleportTransition(
                    nether, new Vec3(0.5, 100, 0.5), Vec3.ZERO, 0, 0, TeleportTransition.DO_NOTHING));
        }
        ServerPlayer respawned = players.respawn(player, false, Entity.RemovalReason.KILLED);
        players.remove(respawned);
        LOGGER.info("[{}] mock player journey done", MOD_ID);
    }
}
