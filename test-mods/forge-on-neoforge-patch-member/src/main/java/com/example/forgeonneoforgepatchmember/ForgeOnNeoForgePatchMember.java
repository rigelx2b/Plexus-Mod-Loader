package com.example.forgeonneoforgepatchmember;

import net.minecraft.world.entity.Entity;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge: a Forge mod that calls {@code Entity.canUpdate()}, which only MinecraftForge's patches add. The
 * link check leaves it out on NeoForge before it runs, so it is never constructed there. The call is in a class that
 * uses Forge's API too, so that it is checked as Forge code, not as another loader's code path.
 */
@Mod(ForgeOnNeoForgePatchMember.MOD_ID)
public final class ForgeOnNeoForgePatchMember {

    static final String MOD_ID = "forge_on_neoforge_patch_member";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public ForgeOnNeoForgePatchMember(FMLJavaModLoadingContext context) {
        BusGroup modBus = context.getModBusGroup();
        LOGGER.info("[{}] constructed with mod bus group {}", MOD_ID, modBus.name());
    }

    /** Forge's patch member, called on a game class. */
    static boolean canUpdate(Entity entity) {
        return entity.canUpdate();
    }
}
