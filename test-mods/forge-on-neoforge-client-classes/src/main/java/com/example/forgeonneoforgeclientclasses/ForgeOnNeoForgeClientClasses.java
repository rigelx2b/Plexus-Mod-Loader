package com.example.forgeonneoforgeclientclasses;

import net.minecraft.resources.Identifier;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.client.gui.overlay.ForgeLayeredDraw;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Forge on NeoForge (ADR-0051 42): a Forge mod that, on a server, makes a stack of Forge's GUI layers and asks Forge's
 * client command handler for its command source. Simple Voice Chat adds its layers in an {@code
 * AddGuiOverlayLayersEvent} listener and spark reads the client command source after {@code FMLClientSetupEvent}, both
 * on a client only. It logs what each call gives, so that the same mod on MinecraftForge ({@code forgeClientClasses})
 * and on NeoForge ({@code forgeOnNeoForgeClientClasses}) can be compared.
 */
@Mod(ForgeOnNeoForgeClientClasses.MOD_ID)
public final class ForgeOnNeoForgeClientClasses {

    static final String MOD_ID = "forge_on_neoforge_client_classes";

    public ForgeOnNeoForgeClientClasses() {
        ServerStartedEvent.BUS.addListener(event -> {
            String layers;
            try {
                ForgeLayeredDraw draw = new ForgeLayeredDraw(Identifier.fromNamespaceAndPath(MOD_ID, "probe"));
                layers = "made " + draw.getName();
            } catch (NoClassDefFoundError e) {
                // What the call gives on a server is the point of this mod, so the error is its answer.
                layers = "NoClassDefFoundError " + e.getMessage();
            }
            System.out.println("[" + MOD_ID + "] ForgeLayeredDraw on a server: " + layers);
            String source;
            try {
                source = "got " + ClientCommandHandler.getSource();
            } catch (RuntimeException | LinkageError e) {
                // It reaches LocalPlayer, a client class. MinecraftForge's dist cleaner refuses to load it on a server
                // (a RuntimeException); NeoForge's server has no such class (a NoClassDefFoundError).
                source = "fails (" + e.getClass().getName() + ": " + e.getMessage() + ")";
            }
            System.out.println("[" + MOD_ID + "] ClientCommandHandler.getSource() on a server: " + source);
        });
    }
}
