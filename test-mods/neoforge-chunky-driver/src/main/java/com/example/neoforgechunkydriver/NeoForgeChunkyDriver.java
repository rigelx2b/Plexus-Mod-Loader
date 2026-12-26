package com.example.neoforgechunkydriver;

import java.lang.reflect.Method;
import java.util.function.Consumer;
import net.minecraft.server.MinecraftServer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Drives Chunky, a MinecraftForge mod that NeoForge runs (Forge on NeoForge, ADR-0051), on the game test server: once
 * the server has started it checks that Chunky's command is registered, listens to Chunky's API for the end of a task,
 * and runs Chunky's commands for a small task in the overworld. Chunky's task reads and generates chunks
 * through its Mixin invokers and accessors, so a finished task means Chunky's mixins were applied. The game test
 * server keeps running until the task is done or {@link #TIMEOUT_TICKS} have passed ({@code MultipleTestTrackerChunkyMixin}).
 *
 * <p>Thread: the server thread.
 */
@Mod(NeoForgeChunkyDriver.MOD_ID)
public final class NeoForgeChunkyDriver {

    static final String MOD_ID = "neoforge_chunky_driver";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    private static final String PREFIX = "[neoforge_chunky_driver] ";
    private static final String WORLD = "minecraft:overworld";
    private static final int TIMEOUT_TICKS = 2400;

    private static volatile boolean done;
    private static volatile boolean finished;
    private static boolean started;
    private static int ticks;

    public NeoForgeChunkyDriver() {
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, NeoForgeChunkyDriver::serverStarted);
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, NeoForgeChunkyDriver::serverTick);
    }

    /** Whether the driver is done: Chunky's task finished, or the driver gave up waiting for it. */
    public static boolean done() {
        return done;
    }

    private static void serverStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        boolean registered = server.getCommands().getDispatcher().getRoot().getChild("chunky") != null;
        LOGGER.info(PREFIX + "chunky command registered: {}", registered);
        if (!registered) {
            done = true;
            return;
        }
        try {
            onGenerationComplete(world -> {
                LOGGER.info(PREFIX + "chunky generation complete event for {}", world);
                finished = true;
            });
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.error(PREFIX + "Chunky's API could not be read", e);
            done = true;
            return;
        }
        for (String command :
                new String[] {"chunky world " + WORLD, "chunky center 0 0", "chunky radius 24", "chunky start"}) {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
        }
        started = true;
    }

    private static void serverTick(ServerTickEvent.Post event) {
        if (!started || done) {
            return;
        }
        ticks++;
        if (finished) {
            LOGGER.info(PREFIX + "chunky task done: true ({} ticks)", ticks);
            done = true;
        } else if (ticks >= TIMEOUT_TICKS) {
            LOGGER.error(PREFIX + "chunky task done: false (still running after {} ticks)", ticks);
            done = true;
        }
    }

    /**
     * {@code ChunkyProvider.get().getApi().onGenerationComplete(listener)}, with each event's world, by reflection: the
     * driver is not built with Chunky.
     */
    private static void onGenerationComplete(Consumer<String> listener) throws ReflectiveOperationException {
        Object chunky = Class.forName("org.popcraft.chunky.ChunkyProvider")
                .getMethod("get")
                .invoke(null);
        Object api = chunky.getClass().getMethod("getApi").invoke(chunky);
        Method world = Class.forName("org.popcraft.chunky.api.event.task.GenerationCompleteEvent")
                .getMethod("world");
        Consumer<Object> events = event -> {
            try {
                listener.accept((String) world.invoke(event));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        };
        Class.forName("org.popcraft.chunky.api.ChunkyAPI")
                .getMethod("onGenerationComplete", Consumer.class)
                .invoke(api, events);
    }
}
