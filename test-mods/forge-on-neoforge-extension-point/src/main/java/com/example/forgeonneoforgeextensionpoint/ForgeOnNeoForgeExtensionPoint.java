package com.example.forgeonneoforgeextensionpoint;

import net.minecraftforge.fml.IExtensionPoint;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/**
 * Forge on NeoForge: a Forge mod that registers display tests on its loading context the ways Forge mods do, through
 * {@code registerExtensionPoint} with its own {@code IExtensionPoint.DisplayTest} and through {@code
 * registerDisplayTest} with one of Forge's own.
 */
@Mod(ForgeOnNeoForgeExtensionPoint.MOD_ID)
public final class ForgeOnNeoForgeExtensionPoint {

    static final String MOD_ID = "forge_on_neoforge_extension_point";

    public ForgeOnNeoForgeExtensionPoint(FMLJavaModLoadingContext context) {
        context.registerExtensionPoint(
                IExtensionPoint.DisplayTest.class,
                () -> new IExtensionPoint.DisplayTest(
                        () -> IExtensionPoint.DisplayTest.IGNORESERVERONLY, (remote, network) -> true));
        context.registerDisplayTest(IExtensionPoint.DisplayTest.IGNORE_ALL_VERSION);
        System.out.println("[" + MOD_ID + "] display tests registered");
    }
}
