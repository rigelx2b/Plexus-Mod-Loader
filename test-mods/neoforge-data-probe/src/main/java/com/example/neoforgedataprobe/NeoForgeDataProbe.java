package com.example.neoforgedataprobe;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Logs, once the game test server has started, whether entries that data-only mods add are in the game's data pack
 * registries: the damage type of {@code forge-on-neoforge-data-only} and a structure of the corpus's Dungeons and
 * Taverns, both data-only MinecraftForge mods ({@code lowcodefml}) that NeoForge's FML loads (Forge on NeoForge,
 * ADR-0051 23).
 *
 * <p>Thread: the server thread.
 */
@Mod(NeoForgeDataProbe.MOD_ID)
public final class NeoForgeDataProbe {

    static final String MOD_ID = "neoforge_data_probe";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    private static final String PREFIX = "[neoforge_data_probe] ";

    public NeoForgeDataProbe() {
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, NeoForgeDataProbe::serverStarted);
    }

    private static void serverStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        log(server, Registries.DAMAGE_TYPE, "forge_on_neoforge_data_only:plexus_probe");
        log(server, Registries.STRUCTURE, "nova_structures:badlands_miner_outpost");
    }

    private static <T> void log(MinecraftServer server, ResourceKey<? extends Registry<T>> registry, String id) {
        Registry<T> entries = server.registryAccess().lookupOrThrow(registry);
        LOGGER.info(PREFIX + "{} {}: {}", registry.identifier(), id, entries.containsKey(Identifier.parse(id)));
    }
}
