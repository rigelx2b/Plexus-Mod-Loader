package com.example.neoforgepermissionhandler;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.handler.IPermissionHandler;
import net.neoforged.neoforge.server.permission.nodes.PermissionDynamicContext;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;

/**
 * Plexus Mod Loader test mod (ADR-0051 43): a NeoForge permission mod in small, as LuckPerms is one. It registers its
 * handler, makes it the server's ({@code permissionHandler} of NeoForge's server config, set once the server configs
 * are loaded), and answers {@code false} for the Forge test node {@code forge_on_neoforge_permission.probe.allowed},
 * whose default is {@code true}; every other node gets its default. When the handler is made it logs whether NeoForge
 * gave it that Forge node.
 */
@Mod(NeoForgePermissionHandler.MOD_ID)
public final class NeoForgePermissionHandler {

    static final String MOD_ID = "neoforge_permission_handler";
    static final Identifier ID = Identifier.fromNamespaceAndPath(MOD_ID, "test");
    static final String DENIED = "forge_on_neoforge_permission.probe.allowed";

    public NeoForgePermissionHandler() {
        NeoForge.EVENT_BUS.addListener(
                (PermissionGatherEvent.Handler event) -> event.addPermissionHandler(ID, Handler::new));
        NeoForge.EVENT_BUS.addListener(
                (ServerAboutToStartEvent event) -> permissionHandler().set(ID.toString()));
    }

    /**
     * NeoForge's {@code permissionHandler} setting: in {@code NeoForgeServerConfig} up to 26.2, in {@code
     * NeoForgeSyncedConfig} from 26.3, found by name as this mod is built against 26.2.
     */
    @SuppressWarnings("unchecked")
    private static ModConfigSpec.ConfigValue<String> permissionHandler() {
        for (String name : new String[] {"NeoForgeServerConfig", "NeoForgeSyncedConfig"}) {
            try {
                Class<?> config = Class.forName("net.neoforged.neoforge.common.config." + name);
                Object instance = config.getField("INSTANCE").get(null);
                return (ModConfigSpec.ConfigValue<String>)
                        config.getField("permissionHandler").get(instance);
            } catch (ClassNotFoundException e) {
                // the other release's name
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("NeoForge's " + name + " has no permissionHandler setting", e);
            }
        }
        throw new IllegalStateException("NeoForge has no permissionHandler setting this mod knows");
    }

    /** Answers {@code false} for {@link #DENIED}, the default for every other node. */
    private static final class Handler implements IPermissionHandler {

        private final Set<PermissionNode<?>> nodes;

        Handler(Collection<PermissionNode<?>> nodes) {
            this.nodes = Set.copyOf(nodes);
            boolean forgeNode =
                    nodes.stream().anyMatch(node -> node.getNodeName().equals(DENIED));
            System.out.println(
                    "[" + MOD_ID + "] handler made for " + nodes.size() + " node(s); has " + DENIED + ": " + forgeNode);
        }

        @Override
        public Identifier getIdentifier() {
            return ID;
        }

        @Override
        public Set<PermissionNode<?>> getRegisteredNodes() {
            return nodes;
        }

        @Override
        public <T> T getPermission(
                ServerPlayer player, PermissionNode<T> node, PermissionDynamicContext<?>... context) {
            return answer(player, player.getUUID(), node, context);
        }

        @Override
        public <T> T getOfflinePermission(UUID player, PermissionNode<T> node, PermissionDynamicContext<?>... context) {
            return answer(null, player, node, context);
        }

        @SuppressWarnings("unchecked")
        private static <T> T answer(
                ServerPlayer player, UUID uuid, PermissionNode<T> node, PermissionDynamicContext<?>... context) {
            if (node.getNodeName().equals(DENIED)) {
                return (T) Boolean.FALSE;
            }
            return node.getDefaultResolver().resolve(player, uuid, context);
        }
    }
}
