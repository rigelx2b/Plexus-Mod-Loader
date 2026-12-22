package com.example.forgeonneoforgeconfig;

import fuzs.forgeconfigapiport.forge.api.v5.NeoForgeConfigRegistry;
import java.nio.file.Files;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * A NeoForge config registered as Forge mods do through Forge Config API Port: NeoForge loads it, and the mod hears of it
 * through Forge's {@code ModConfigEvent.Loading} (ADR-0051 M5).
 */
final class ForgeOnNeoForgePortedConfig {

    private static final String FILE = ForgeOnNeoForgeConfig.MOD_ID + "-ported.toml";
    private static final ModConfigSpec SPEC;
    private static final ModConfigSpec.IntValue SIZE;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        SIZE = builder.comment("A size from 0 to 10").defineInRange("size", 7, 0, 10);
        SPEC = builder.build();
    }

    private ForgeOnNeoForgePortedConfig() {}

    static void register(BusGroup modBus) {
        NeoForgeConfigRegistry.INSTANCE.register(ForgeOnNeoForgeConfig.MOD_ID, ModConfig.Type.COMMON, SPEC, FILE);
        ModConfigEvent.Loading.getBus(modBus).addListener(ForgeOnNeoForgePortedConfig::loading);
    }

    private static void loading(ModConfigEvent.Loading event) {
        ModConfig config = event.getConfig();
        if (config.getFileName().equals(FILE)) {
            ForgeOnNeoForgeConfig.log("NeoForge config loaded, by Forge's event: " + config.getType() + " of "
                    + config.getModId() + ", size " + SIZE.get() + ", in the event "
                    + config.getConfigData().get("size") + ", file exists " + Files.exists(config.getFullPath()));
        }
    }
}
