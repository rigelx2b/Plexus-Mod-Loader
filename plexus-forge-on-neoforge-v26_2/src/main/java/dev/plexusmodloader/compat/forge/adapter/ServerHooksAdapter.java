package dev.plexusmodloader.compat.forge.adapter;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.server.ServerLifecycleHooks;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * Forge's {@code ServerLifecycleHooks.getCurrentServer()}: its field is set by MinecraftForge's own server start, which
 * does not run here, so it is set when NeoForge's server is about to start and cleared when it has stopped.
 */
public final class ServerHooksAdapter implements ForgeAdapter {

    private static final VarHandle CURRENT;

    static {
        try {
            CURRENT = MethodHandles.privateLookupIn(ServerLifecycleHooks.class, MethodHandles.lookup())
                    .findStaticVarHandle(ServerLifecycleHooks.class, "currentServer", MinecraftServer.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @Override
    public void install(AdapterHost host) {
        host.game()
                .addListener(
                        EventPriority.HIGHEST,
                        false,
                        ServerAboutToStartEvent.class,
                        event -> CURRENT.setVolatile(event.getServer()));
        host.game()
                .addListener(
                        EventPriority.LOWEST,
                        false,
                        ServerStoppedEvent.class,
                        event -> CURRENT.setVolatile((MinecraftServer) null));
    }
}
