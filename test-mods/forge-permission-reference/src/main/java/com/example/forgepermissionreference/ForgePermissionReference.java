package com.example.forgepermissionreference;

import com.example.forgeonneoforgepermission.ForgeOnNeoForgePermission;
import java.util.UUID;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.permission.events.PermissionGatherEvent;
import net.minecraftforge.server.permission.handler.DefaultPermissionHandler;
import net.minecraftforge.server.permission.handler.IPermissionHandler;

/**
 * The reference for Forge on NeoForge's permission answers (ADR-0051 43), on MinecraftForge only ({@code
 * forgePermission}): MinecraftForge does not initialise its permission API on Mojang's game test server, so this mod
 * does what Forge's {@code PermissionAPI.initializePermissionAPI} does without a permission mod. It posts Forge's
 * {@code PermissionGatherEvent.Nodes}, makes Forge's own {@code DefaultPermissionHandler} of the nodes gathered, and
 * logs its answers for the {@code forge-on-neoforge-permission} nodes, for a player who is not online.
 */
@Mod(ForgePermissionReference.MOD_ID)
public final class ForgePermissionReference {

    static final String MOD_ID = "forge_permission_reference";

    public ForgePermissionReference() {
        ServerStartedEvent.BUS.addListener(event -> {
            PermissionGatherEvent.Nodes nodes = new PermissionGatherEvent.Nodes();
            PermissionGatherEvent.Nodes.BUS.post(nodes);
            IPermissionHandler handler = new DefaultPermissionHandler(nodes.getNodes());
            UUID player = new UUID(0, 1);
            System.out.println("[" + MOD_ID + "] " + handler.getIdentifier() + " gives probe.allowed = "
                    + handler.getOfflinePermission(player, ForgeOnNeoForgePermission.ALLOWED)
                    + ", probe.limit = " + handler.getOfflinePermission(player, ForgeOnNeoForgePermission.LIMIT)
                    + ", probe.limit in the nether = "
                    + handler.getOfflinePermission(
                            player,
                            ForgeOnNeoForgePermission.LIMIT,
                            ForgeOnNeoForgePermission.WORLD.createContext("nether")));
        });
    }
}
