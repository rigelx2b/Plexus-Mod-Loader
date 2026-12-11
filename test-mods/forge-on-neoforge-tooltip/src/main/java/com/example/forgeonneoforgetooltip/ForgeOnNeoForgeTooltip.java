package com.example.forgeonneoforgetooltip;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge (ADR-0051 25): a Forge mod that adds a line in Forge's {@code ItemTooltipEvent}, which NeoForge's is
 * passed on as with the constructor shape of the release, and asks the server for a stack's tooltip.
 */
@Mod(ForgeOnNeoForgeTooltip.MOD_ID)
public final class ForgeOnNeoForgeTooltip {

    static final String MOD_ID = "forge_on_neoforge_tooltip";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    private static final String LINE = MOD_ID + " line";

    private final AtomicInteger calls = new AtomicInteger();

    public ForgeOnNeoForgeTooltip() {
        ItemTooltipEvent.BUS.addListener(this::tooltip);
        ServerStartedEvent.BUS.addListener(this::serverStarted);
        LOGGER.info("[{}] constructed", MOD_ID);
    }

    private void tooltip(ItemTooltipEvent event) {
        calls.incrementAndGet();
        if (event.getItemStack().is(Items.STONE)) {
            event.getToolTip().add(Component.literal(LINE));
        }
    }

    private void serverStarted(ServerStartedEvent event) {
        List<Component> lines = new ItemStack(Items.STONE)
                .getTooltipLines(Item.TooltipContext.of(event.getServer().overworld()), null, TooltipFlag.NORMAL);
        boolean added = lines.stream().anyMatch(line -> line.getString().equals(LINE));
        LOGGER.info(
                "[{}] ItemTooltipEvent listener calls {}, line added to the tooltip {}", MOD_ID, calls.get(), added);
    }
}
