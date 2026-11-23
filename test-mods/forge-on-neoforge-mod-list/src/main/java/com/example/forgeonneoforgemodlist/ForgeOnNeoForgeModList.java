package com.example.forgeonneoforgemodlist;

import java.util.Optional;
import net.minecraftforge.fml.ModContainer;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.forgespi.language.IModInfo;

/**
 * Forge on NeoForge: a Forge mod that reads Forge's {@code ModList} and {@code ModLoadingContext} as Forge mods do, in
 * its constructor and when it gets {@code FMLCommonSetupEvent}. Its peer mod ({@code forge_on_neoforge_mod_list_peer})
 * checks for this one the same way, so that whichever FML constructs first sees the other.
 */
@Mod(ForgeOnNeoForgeModList.MOD_ID)
public final class ForgeOnNeoForgeModList {

    static final String MOD_ID = "forge_on_neoforge_mod_list";
    static final String PEER = "forge_on_neoforge_mod_list_peer";
    static final String NEOFORGE_MOD = "neoforge_gametest_harness";

    // Forge marks ModLoadingContext.get() for removal; Forge mods still call it.
    @SuppressWarnings("removal")
    public ForgeOnNeoForgeModList(FMLJavaModLoadingContext context) {
        Optional<? extends ModContainer> self = ModList.getModContainerById(MOD_ID);
        IModInfo info = self.map(ModContainer::getModInfo).orElse(null);
        System.out.println("[" + MOD_ID + "] ModList.isLoaded(" + PEER + ") = " + ModList.isLoaded(PEER)
                + ", ModList.isLoaded(" + NEOFORGE_MOD + ") = " + ModList.isLoaded(NEOFORGE_MOD) + ", ModList.size() = "
                + ModList.size());
        System.out.println("[" + MOD_ID + "] ModList.getModContainerById(" + MOD_ID + "): "
                + (info == null
                        ? "absent"
                        : info.getModId() + " " + info.getVersion() + " \"" + info.getDisplayName() + "\""));
        ModLoadingContext loading = ModLoadingContext.get();
        System.out.println("[" + MOD_ID + "] ModLoadingContext.get() in the constructor: active namespace "
                + loading.getActiveNamespace() + ", container "
                + loading.getContainer().getModId());
        FMLCommonSetupEvent.getBus(context.getModBusGroup()).addListener(event -> {
            System.out.println("[" + MOD_ID + "] ModLoadingContext.get() in common setup: " + "active namespace "
                    + ModLoadingContext.get().getActiveNamespace());
            // ADR-0051 24: the mod infos of the Forge mods' containers, sorted for a stable line.
            System.out.println("[" + MOD_ID + "] ModList.getMods() in common setup: "
                    + ModList.getMods().stream()
                            .map(IModInfo::getModId)
                            .sorted()
                            .toList());
        });
    }
}
