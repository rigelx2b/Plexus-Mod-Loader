package com.example.forgeonneoforgepermission;

import java.util.List;
import java.util.UUID;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.permission.PermissionAPI;
import net.minecraftforge.server.permission.events.PermissionGatherEvent;
import net.minecraftforge.server.permission.nodes.PermissionDynamicContext;
import net.minecraftforge.server.permission.nodes.PermissionDynamicContextKey;
import net.minecraftforge.server.permission.nodes.PermissionNode;
import net.minecraftforge.server.permission.nodes.PermissionTypes;

/**
 * Forge on NeoForge (ADR-0051 43): a Forge mod with two permission nodes, as Simple Voice Chat and spark register
 * theirs: a boolean one and an integer one with a dynamic context key. Once the server has started it asks Forge's
 * {@code PermissionAPI} for both, for a player who is not online, and logs the answers and the handler that gave them.
 * Without a permission mod the answers are those of Forge's default handler ({@code forge-permission-reference}, on
 * MinecraftForge in {@code forgePermission}) under NeoForge too ({@code forgeOnNeoForgePermission}); with a NeoForge
 * permission mod they are its handler's ({@code forgeOnNeoForgePermissionHandler}).
 */
@Mod(ForgeOnNeoForgePermission.MOD_ID)
public final class ForgeOnNeoForgePermission {

    static final String MOD_ID = "forge_on_neoforge_permission";

    // Public for forge-permission-reference, which asks Forge's default handler for these nodes.

    public static final PermissionDynamicContextKey<String> WORLD =
            new PermissionDynamicContextKey<>(String.class, "world", world -> world);

    public static final PermissionNode<Boolean> ALLOWED =
            new PermissionNode<>(MOD_ID, "probe.allowed", PermissionTypes.BOOLEAN, (player, uuid, contexts) -> true);

    public static final PermissionNode<Integer> LIMIT = new PermissionNode<>(
            MOD_ID,
            "probe.limit",
            PermissionTypes.INTEGER,
            (player, uuid, contexts) -> {
                for (PermissionDynamicContext<?> context : contexts) {
                    if (context.getDynamic().equals(WORLD) && "nether".equals(context.getValue())) {
                        return 3;
                    }
                }
                return 7;
            },
            WORLD);

    public ForgeOnNeoForgePermission() {
        PermissionGatherEvent.Nodes.BUS.addListener(event -> event.addNodes(ALLOWED, LIMIT));
        ServerStartedEvent.BUS.addListener(event -> {
            if (PermissionAPI.getActivePermissionHandler() == null) {
                // MinecraftForge initialises its permission API on dedicated and integrated servers only, not on
                // Mojang's game test server (forgePermission compares with Forge's default handler there instead).
                System.out.println("[" + MOD_ID + "] Forge's permission API is not initialised on this server");
                return;
            }
            UUID player = new UUID(0, 1);
            System.out.println("[" + MOD_ID + "] nodes registered: "
                    + PermissionAPI.getRegisteredNodes().containsAll(List.of(ALLOWED, LIMIT)));
            System.out.println("[" + MOD_ID + "] probe.allowed = " + PermissionAPI.getOfflinePermission(player, ALLOWED)
                    + ", probe.limit = " + PermissionAPI.getOfflinePermission(player, LIMIT)
                    + ", probe.limit in the nether = "
                    + PermissionAPI.getOfflinePermission(player, LIMIT, WORLD.createContext("nether")));
            System.out.println("[" + MOD_ID + "] permission handler: " + PermissionAPI.getActivePermissionHandler());
        });
    }
}
