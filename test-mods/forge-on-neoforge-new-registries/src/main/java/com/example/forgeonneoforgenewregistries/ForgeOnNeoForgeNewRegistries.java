package com.example.forgeonneoforgenewregistries;

import com.mojang.serialization.Codec;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DataPackRegistryEvent;
import net.minecraftforge.registries.NewRegistryEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge, ADR-0051 57: a Forge mod that listens to Forge's {@code NewRegistryEvent} and {@code
 * DataPackRegistryEvent.NewRegistry} on their static buses, as TerraBlender does, adds a data pack registry with {@code
 * dataPackRegistry(key, codec)} and a synced one with {@code dataPackRegistry(key, codec, networkCodec)}, and, once the
 * server has started, reads the entry of each that comes from the mod's data.
 */
@Mod(ForgeOnNeoForgeNewRegistries.MOD_ID)
public final class ForgeOnNeoForgeNewRegistries {

    static final String MOD_ID = "forge_on_neoforge_new_registries";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    static final ResourceKey<Registry<Probe>> PROBES =
            ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath(MOD_ID, "probe"));
    static final ResourceKey<Registry<Probe>> SYNCED_PROBES =
            ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath(MOD_ID, "synced_probe"));

    private static int newRegistryCalls;
    private static int dataPackCalls;

    /** A data pack registry entry: one string. */
    record Probe(String value) {
        static final Codec<Probe> CODEC =
                Codec.STRING.fieldOf("value").xmap(Probe::new, Probe::value).codec();
    }

    public ForgeOnNeoForgeNewRegistries() {
        NewRegistryEvent.BUS.addListener(ForgeOnNeoForgeNewRegistries::newRegistry);
        DataPackRegistryEvent.NewRegistry.BUS.addListener(ForgeOnNeoForgeNewRegistries::dataPackRegistries);
        ServerStartedEvent.BUS.addListener(ForgeOnNeoForgeNewRegistries::serverStarted);
        LOGGER.info("[{}] constructed", MOD_ID);
    }

    private static void newRegistry(NewRegistryEvent event) {
        newRegistryCalls++;
    }

    private static void dataPackRegistries(DataPackRegistryEvent.NewRegistry event) {
        dataPackCalls++;
        event.dataPackRegistry(PROBES, Probe.CODEC);
        event.dataPackRegistry(SYNCED_PROBES, Probe.CODEC, Probe.CODEC);
    }

    private static void serverStarted(ServerStartedEvent event) {
        LOGGER.info(
                "[{}] NewRegistryEvent listener calls: {}, DataPackRegistryEvent.NewRegistry listener calls: {}",
                MOD_ID,
                newRegistryCalls,
                dataPackCalls);
        LOGGER.info(
                "[{}] data pack registry entry: {}, synced data pack registry entry: {}",
                MOD_ID,
                entry(event.getServer(), PROBES),
                entry(event.getServer(), SYNCED_PROBES));
    }

    private static String entry(MinecraftServer server, ResourceKey<Registry<Probe>> key) {
        return server.registryAccess()
                .lookup(key)
                .map(registry -> {
                    Probe probe = registry.getValue(Identifier.fromNamespaceAndPath(MOD_ID, "first"));
                    return probe == null ? "missing" : probe.value();
                })
                .orElse("no registry");
    }
}
