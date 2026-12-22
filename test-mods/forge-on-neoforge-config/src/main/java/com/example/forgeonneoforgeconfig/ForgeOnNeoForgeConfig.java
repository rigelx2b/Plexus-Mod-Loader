package com.example.forgeonneoforgeconfig;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;

/**
 * Forge on NeoForge, F-N6: a Forge mod with a {@code COMMON} and a {@code SERVER} config built with Forge's {@code
 * ForgeConfigSpec} and registered on its context. It reads a value before the config is loaded (its default, as in a
 * player's Forge), writes its {@code COMMON} file first with a value out of range (as a player might edit it) so that
 * the loaded config is the corrected file, and reports where its {@code SERVER} config lives once the server has
 * started.
 */
@Mod(ForgeOnNeoForgeConfig.MOD_ID)
public final class ForgeOnNeoForgeConfig {

    static final String MOD_ID = "forge_on_neoforge_config";

    private static final ForgeConfigSpec COMMON_SPEC;
    private static final ForgeConfigSpec.IntValue COUNT;
    private static final ForgeConfigSpec.BooleanValue ENABLED;
    private static final ForgeConfigSpec SERVER_SPEC;
    private static final ForgeConfigSpec.ConfigValue<String> GREETING;
    private static final ForgeConfigSpec CLIENT_SPEC;
    private static final ForgeConfigSpec.DoubleValue SCALE;

    static {
        ForgeConfigSpec.Builder common = new ForgeConfigSpec.Builder();
        COUNT = common.comment("A count from 0 to 10").defineInRange("count", 5, 0, 10);
        ENABLED = common.comment("Whether it is on").define("enabled", true);
        COMMON_SPEC = common.build();
        ForgeConfigSpec.Builder server = new ForgeConfigSpec.Builder();
        GREETING = server.comment("A greeting").define("greeting", "hello");
        SERVER_SPEC = server.build();
        ForgeConfigSpec.Builder client = new ForgeConfigSpec.Builder();
        SCALE = client.comment("A scale from 0.5 to 2").defineInRange("scale", 1.5, 0.5, 2.0);
        CLIENT_SPEC = client.build();
    }

    private final Path commonFile = FMLPaths.CONFIGDIR.get().resolve(MOD_ID + "-common.toml");
    private volatile boolean commonLoaded;
    private volatile ModConfig serverConfig;

    public ForgeOnNeoForgeConfig(FMLJavaModLoadingContext context) {
        BusGroup modBus = context.getModBusGroup();
        log("count read in the constructor: " + COUNT.get());
        try {
            Files.createDirectories(commonFile.getParent());
            Files.writeString(commonFile, "count = 42\nenabled = false\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        context.registerConfig(ModConfig.Type.COMMON, COMMON_SPEC);
        context.registerConfig(ModConfig.Type.SERVER, SERVER_SPEC);
        // Forge loads CLIENT configs on a client only.
        context.registerConfig(ModConfig.Type.CLIENT, CLIENT_SPEC);
        ModConfigEvent.Loading.getBus(modBus).addListener(this::loading);
        ForgeOnNeoForgePortedConfig.register(modBus);
        FMLCommonSetupEvent.getBus(modBus).addListener(this::commonSetup);
        ServerStartedEvent.BUS.addListener(this::serverStarted);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ForgeOnNeoForgeConfigScreen.register(context);
        }
    }

    private void loading(ModConfigEvent.Loading event) {
        ModConfig config = event.getConfig();
        if (config.getFileName().equals(MOD_ID + "-common.toml")) {
            commonLoaded = true;
            log("COMMON config loaded from " + config.getFileName() + ": count " + COUNT.get() + ", enabled "
                    + ENABLED.get());
        } else if (config.getType() == ModConfig.Type.SERVER) {
            serverConfig = config;
            log("SERVER config loaded from " + config.getFileName() + ": greeting " + GREETING.get());
        } else if (config.getType() == ModConfig.Type.CLIENT) {
            log("CLIENT config loaded from " + config.getFileName() + ": scale " + SCALE.get());
        }
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        String file;
        try {
            file = Files.readString(commonFile);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        log("common setup: COMMON config loaded before it " + commonLoaded + ", count " + COUNT.get()
                + ", corrected file holds count = 10 " + file.contains("count = 10"));
    }

    private void serverStarted(ServerStartedEvent event) {
        ModConfig config = serverConfig;
        if (config == null) {
            log("server started: no SERVER config loaded");
            return;
        }
        Path folder = event.getServer()
                .getWorldPath(LevelResource.ROOT)
                .resolve("serverconfig")
                .normalize();
        Path file = config.getFullPath().toAbsolutePath().normalize();
        log("server started: SERVER config in the world's serverconfig folder "
                + file.startsWith(folder.toAbsolutePath()) + ", file exists " + Files.exists(file));
    }

    static void log(String message) {
        System.out.println("[" + MOD_ID + "] " + message);
    }
}
