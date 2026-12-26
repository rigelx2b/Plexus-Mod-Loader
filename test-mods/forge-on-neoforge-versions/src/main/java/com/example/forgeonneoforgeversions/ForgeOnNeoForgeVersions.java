package com.example.forgeonneoforgeversions;

import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.versions.forge.ForgeVersion;
import net.minecraftforge.versions.mcp.MCPVersion;

/**
 * Forge on NeoForge (ADR-0051 40): a Forge mod that reads the Forge and Minecraft versions from Forge's {@code
 * ForgeVersion} and {@code MCPVersion} on a server, as spark's platform information does. Both read the versions of
 * their packages in Forge's {@code universal} jar's manifest. It logs what it reads, so that the same mod on
 * MinecraftForge ({@code forgeVersions}) and on NeoForge ({@code forgeOnNeoForgeVersions}) can be compared.
 */
@Mod(ForgeOnNeoForgeVersions.MOD_ID)
public final class ForgeOnNeoForgeVersions {

    static final String MOD_ID = "forge_on_neoforge_versions";

    public ForgeOnNeoForgeVersions() {
        ServerStartedEvent.BUS.addListener(event -> {
            String answer;
            try {
                answer = "Forge " + ForgeVersion.getVersion() + " (spec " + ForgeVersion.getSpec() + "), Minecraft "
                        + MCPVersion.getMCVersion();
            } catch (ExceptionInInitializerError e) {
                // Either class fails in its initialiser when its package has no versions; that is the answer here.
                answer = "ExceptionInInitializerError " + e.getCause();
            }
            System.out.println("[" + MOD_ID + "] versions on a server: " + answer);
        });
    }
}
