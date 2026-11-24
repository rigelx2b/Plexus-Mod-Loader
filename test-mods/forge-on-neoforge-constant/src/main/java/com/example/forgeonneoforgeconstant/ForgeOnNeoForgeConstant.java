package com.example.forgeonneoforgeconstant;

import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Forge on NeoForge (ADR-0051 26): logs the range of a sound without a fixed range, which its mixin doubles. */
@Mod(ForgeOnNeoForgeConstant.MOD_ID)
public final class ForgeOnNeoForgeConstant {

    static final String MOD_ID = "forge_on_neoforge_constant";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public ForgeOnNeoForgeConstant() {
        ServerStartedEvent.BUS.addListener(event -> {
            SoundEvent sound = SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath(MOD_ID, "probe"));
            LOGGER.info("[{}] range of a variable range sound at volume 1: {}", MOD_ID, sound.getRange(1.0f));
        });
        LOGGER.info("[{}] constructed", MOD_ID);
    }
}
