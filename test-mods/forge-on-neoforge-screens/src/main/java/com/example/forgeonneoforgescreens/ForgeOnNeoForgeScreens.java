package com.example.forgeonneoforgescreens;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.client.event.ClientChatEvent;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.client.event.ContainerScreenEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.event.SystemMessageReceivedEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge, ADR-0051 74, client only: listens to Forge's screen drawing, container screen, chat and crafting
 * events, which the host passes on from NeoForge's, in a game that posts them itself ({@code neoforge-window-driver}
 * opens the screens, crafts and chats). Each listener logs its first call per screen class and leaves a mark a
 * screenshot shows: a label drawn by each drawing event, the foreground's just above the container's top left corner,
 * and a suffix added to each chat message.
 */
@Mod(ForgeOnNeoForgeScreens.MOD_ID)
public final class ForgeOnNeoForgeScreens {

    static final String MOD_ID = "forge_on_neoforge_screens";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    private static final int RED = 0xFFFF5555;
    private static final int GREEN = 0xFF55FF55;
    private static final int YELLOW = 0xFFFFFF55;

    private final Set<String> logged = ConcurrentHashMap.newKeySet();

    public ForgeOnNeoForgeScreens(FMLJavaModLoadingContext context) {
        // ADR-0051 137: on Forge's client, work queued in load complete runs on the render thread (JourneyMap makes its
        // minimap's render targets there).
        FMLLoadCompleteEvent.getBus(context.getModBusGroup())
                .addListener(event -> event.enqueueWork(() -> LOGGER.info(
                        "[{}] work queued in load complete ran on the {}",
                        MOD_ID,
                        Minecraft.getInstance().isSameThread()
                                ? "render thread"
                                : "thread " + Thread.currentThread().getName())));
        // ADR-0051 165: Forge's client takes a reload listener registered on the game's manager in load complete, as
        // JourneyMap does; NeoForge's list is unmodifiable on 26.1 and 26.1.1.
        FMLLoadCompleteEvent.getBus(context.getModBusGroup())
                .addListener(event -> event.enqueueWork(() -> {
                    ResourceManagerReloadListener listener = resources -> {};
                    ((ReloadableResourceManager) Minecraft.getInstance().getResourceManager())
                            .registerReloadListener(listener);
                    LOGGER.info("[{}] reload listener registered in load complete", MOD_ID);
                }));
        ScreenEvent.Render.Pre.BUS.addListener(event -> {
            once("ScreenEvent.Render.Pre for " + event.getScreen().getClass().getSimpleName());
        });
        ScreenEvent.Render.Post.BUS.addListener(event -> {
            once("ScreenEvent.Render.Post for " + event.getScreen().getClass().getSimpleName());
            event.getGuiGraphics()
                    .text(Minecraft.getInstance().font, "Forge Render.Post", 4, event.getScreen().height - 12, YELLOW);
        });
        ContainerScreenEvent.Render.Background.BUS.addListener(event -> {
            once("ContainerScreenEvent.Render.Background for "
                    + event.getContainerScreen().getClass().getSimpleName());
            event.getGuiGraphics().text(Minecraft.getInstance().font, "Forge Background", 4, 4, RED);
        });
        ContainerScreenEvent.Render.Foreground.BUS.addListener(event -> {
            once("ContainerScreenEvent.Render.Foreground for "
                    + event.getContainerScreen().getClass().getSimpleName());
            event.getGuiGraphics().text(Minecraft.getInstance().font, "Forge Foreground", 0, -10, GREEN);
        });
        PlayerEvent.ItemCraftedEvent.BUS.addListener(event -> LOGGER.info(
                "[{}] ItemCraftedEvent: {} on the {} side",
                MOD_ID,
                event.getCrafting(),
                event.getEntity().level().isClientSide() ? "client" : "server"));
        ClientChatEvent.BUS.addListener(event -> {
            LOGGER.info("[{}] ClientChatEvent: {}", MOD_ID, event.getMessage());
            event.setMessage(event.getMessage() + " +forge-sent");
        });
        ClientChatReceivedEvent.BUS.addListener(event -> {
            LOGGER.info(
                    "[{}] {}: {}",
                    MOD_ID,
                    event.getClass().getSimpleName(),
                    event.getMessage().getString());
            event.setMessage(marked(event.getMessage()));
        });
        SystemMessageReceivedEvent.BUS.addListener(event -> {
            LOGGER.info(
                    "[{}] SystemMessageReceivedEvent: {}",
                    MOD_ID,
                    event.getMessage().getString());
            event.setMessage(marked(event.getMessage()));
        });
        LOGGER.info("[{}] constructed", MOD_ID);
    }

    private static MutableComponent marked(Component message) {
        return message.copy().append(" +forge-received");
    }

    private void once(String what) {
        if (logged.add(what)) {
            LOGGER.info("[{}] {}", MOD_ID, what);
        }
    }
}
