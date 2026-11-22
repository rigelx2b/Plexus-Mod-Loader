package com.example.forgeonneoforgeeventsubscriber;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge, F-N6: a Forge mod whose listeners are all in {@code @Mod.EventBusSubscriber} classes, which Forge's
 * own {@code FMLModContainer} registers while it constructs the mod: one on the mod bus, one on the default bus with a
 * mod bus event and a game event, one on the Forge bus, and one for the client only, which a server does not register.
 */
@Mod(ForgeOnNeoForgeEventSubscriber.MOD_ID)
public final class ForgeOnNeoForgeEventSubscriber {

    static final String MOD_ID = "forge_on_neoforge_event_subscriber";
    static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public ForgeOnNeoForgeEventSubscriber() {
        LOGGER.info("[{}] constructed", MOD_ID);
    }

    /** On the mod bus, named in the annotation. */
    @Mod.EventBusSubscriber(modid = MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModBus {

        private ModBus() {}

        @SubscribeEvent
        public static void commonSetup(FMLCommonSetupEvent event) {
            LOGGER.info("[{}] mod bus subscriber got FMLCommonSetupEvent", MOD_ID);
        }
    }

    /** No bus named: each listener goes to the bus of its event, as Forge picks it. */
    @Mod.EventBusSubscriber(modid = MOD_ID)
    public static final class DefaultBus {

        private DefaultBus() {}

        @SubscribeEvent
        public static void loadComplete(FMLLoadCompleteEvent event) {
            LOGGER.info("[{}] default bus subscriber got FMLLoadCompleteEvent", MOD_ID);
        }

        @SubscribeEvent
        public static void serverStarted(ServerStartedEvent event) {
            LOGGER.info("[{}] default bus subscriber got ServerStartedEvent", MOD_ID);
        }
    }

    /** On Forge's game bus, named in the annotation. */
    @Mod.EventBusSubscriber(modid = MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
    public static final class ForgeBus {

        private ForgeBus() {}

        @SubscribeEvent
        public static void serverStarting(ServerStartingEvent event) {
            LOGGER.info("[{}] Forge bus subscriber got ServerStartingEvent", MOD_ID);
        }
    }

    /** For the dedicated server side, which the game test server runs as: registered there. */
    @Mod.EventBusSubscriber(modid = MOD_ID, value = Dist.DEDICATED_SERVER)
    public static final class ServerOnly {

        private ServerOnly() {}

        @SubscribeEvent
        public static void serverStarted(ServerStartedEvent event) {
            LOGGER.info("[{}] server only subscriber got ServerStartedEvent", MOD_ID);
        }
    }

    /** For the client only: not registered on a server. */
    @Mod.EventBusSubscriber(modid = MOD_ID, value = Dist.CLIENT)
    public static final class ClientOnly {

        private ClientOnly() {}

        @SubscribeEvent
        public static void serverStarted(ServerStartedEvent event) {
            LOGGER.info("[{}] client only subscriber got ServerStartedEvent", MOD_ID);
        }
    }
}
