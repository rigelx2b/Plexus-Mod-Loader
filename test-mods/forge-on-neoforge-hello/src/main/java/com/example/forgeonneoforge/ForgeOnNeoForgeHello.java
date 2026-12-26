package com.example.forgeonneoforge;

import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Forge on NeoForge, F-N2: a Forge mod that uses only its constructor, its mod bus group and FMLCommonSetupEvent. */
@Mod(ForgeOnNeoForgeHello.MOD_ID)
public final class ForgeOnNeoForgeHello {

    static final String MOD_ID = "forge_on_neoforge_hello";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public ForgeOnNeoForgeHello(FMLJavaModLoadingContext context) {
        BusGroup modBus = context.getModBusGroup();
        FMLCommonSetupEvent.getBus(modBus).addListener(this::commonSetup);
        LOGGER.info(
                "[{}] constructed in module {}", MOD_ID, getClass().getModule().getName());
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        LOGGER.info("[{}] {} received", MOD_ID, event.getClass().getSimpleName());
    }
}
