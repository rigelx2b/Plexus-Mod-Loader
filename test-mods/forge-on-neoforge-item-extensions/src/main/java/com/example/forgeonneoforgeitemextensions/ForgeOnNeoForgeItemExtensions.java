package com.example.forgeonneoforgeitemextensions;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Forge on NeoForge (ADR-0051 39): a Forge mod that asks Forge's {@code IClientItemExtensions} for an item's client
 * extensions on a server, which Iceberg's tooltip font lookup does on a client only. It logs what the call gives, so
 * that the same mod on MinecraftForge ({@code forgeItemExtensions}) and on NeoForge ({@code
 * forgeOnNeoForgeItemExtensions}) can be compared: Forge's interface names client classes a server does not have.
 */
@Mod(ForgeOnNeoForgeItemExtensions.MOD_ID)
public final class ForgeOnNeoForgeItemExtensions {

    static final String MOD_ID = "forge_on_neoforge_item_extensions";

    public ForgeOnNeoForgeItemExtensions() {
        // Once the server has started, items have their data components and a stack can be made.
        ServerStartedEvent.BUS.addListener(event -> {
            String answer;
            try {
                IClientItemExtensions stone = IClientItemExtensions.of(new ItemStack(Items.STONE));
                answer = "Forge's default " + (stone == IClientItemExtensions.DEFAULT);
            } catch (NoClassDefFoundError e) {
                // What the call gives on a server is the point of this mod, so the error is its answer.
                answer = "NoClassDefFoundError " + e.getMessage();
            }
            System.out.println("[" + MOD_ID + "] IClientItemExtensions.of(stone) on a server: " + answer);
        });
    }
}
