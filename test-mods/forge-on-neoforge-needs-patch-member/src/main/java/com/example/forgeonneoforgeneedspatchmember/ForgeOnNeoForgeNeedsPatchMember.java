package com.example.forgeonneoforgeneedspatchmember;

import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Forge on NeoForge: a Forge mod that requires forge_on_neoforge_patch_member and uses nothing else. */
@Mod(ForgeOnNeoForgeNeedsPatchMember.MOD_ID)
public final class ForgeOnNeoForgeNeedsPatchMember {

    static final String MOD_ID = "forge_on_neoforge_needs_patch_member";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public ForgeOnNeoForgeNeedsPatchMember() {
        LOGGER.info("[{}] constructed", MOD_ID);
    }
}
