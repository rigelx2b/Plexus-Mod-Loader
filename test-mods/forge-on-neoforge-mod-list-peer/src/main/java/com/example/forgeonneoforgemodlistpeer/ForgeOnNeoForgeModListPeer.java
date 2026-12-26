package com.example.forgeonneoforgemodlistpeer;

import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/** Forge on NeoForge: the peer of {@code forge_on_neoforge_mod_list}, which checks for that mod in its constructor. */
@Mod(ForgeOnNeoForgeModListPeer.MOD_ID)
public final class ForgeOnNeoForgeModListPeer {

    static final String MOD_ID = "forge_on_neoforge_mod_list_peer";

    public ForgeOnNeoForgeModListPeer() {
        System.out.println("[" + MOD_ID + "] ModList.isLoaded(forge_on_neoforge_mod_list) = "
                + ModList.isLoaded("forge_on_neoforge_mod_list"));
    }
}
