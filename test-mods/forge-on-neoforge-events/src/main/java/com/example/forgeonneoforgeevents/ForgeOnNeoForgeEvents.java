package com.example.forgeonneoforgeevents;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLDedicatedServerSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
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

    /** Events logged once each; ticks come every tick. */
    private final Set<String> seen = ConcurrentHashMap.newKeySet();

    public ForgeOnNeoForgeEvents(FMLJavaModLoadingContext context) {
        BusGroup modBus = context.getModBusGroup();
        FMLClientSetupEvent.getBus(modBus).addListener(event -> received("FMLClientSetupEvent"));
        FMLDedicatedServerSetupEvent.getBus(modBus).addListener(event -> received("FMLDedicatedServerSetupEvent"));
        FMLLoadCompleteEvent.getBus(modBus).addListener(event -> received("FMLLoadCompleteEvent"));
        ServerStartingEvent.BUS.addListener(event -> received("ServerStartingEvent"));
        ServerStartedEvent.BUS.addListener(this::serverStarted);
        ServerStoppingEvent.BUS.addListener(event -> received("ServerStoppingEvent"));
        ServerStoppedEvent.BUS.addListener(event -> received("ServerStoppedEvent"));
        TickEvent.ServerTickEvent.Pre.BUS.addListener(event -> received("ServerTickEvent.Pre"));
        TickEvent.ServerTickEvent.Post.BUS.addListener(event -> received("ServerTickEvent.Post"));
        TickEvent.LevelTickEvent.Pre.BUS.addListener(event -> received("LevelTickEvent.Pre on " + event.side()));
        TickEvent.LevelTickEvent.Post.BUS.addListener(event -> received("LevelTickEvent.Post on " + event.side()));
        RegisterCommandsEvent.BUS.addListener(this::registerCommands);
        EntityJoinLevelEvent.BUS.addListener((Predicate<EntityJoinLevelEvent>) ForgeOnNeoForgeEvents::cancelTagged);
        LOGGER.info("[{}] constructed", MOD_ID);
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
        plain.discard();
        LOGGER.info(
                "[{}] EntityJoinLevelEvent: tagged entity joined {}, untagged entity joined {}",
                MOD_ID,
                taggedJoined,
                plainJoined);
    }
}
