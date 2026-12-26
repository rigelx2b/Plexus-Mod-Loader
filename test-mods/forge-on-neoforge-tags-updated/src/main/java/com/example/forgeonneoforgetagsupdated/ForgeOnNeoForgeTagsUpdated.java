package com.example.forgeonneoforgetagsupdated;

import java.util.concurrent.atomic.AtomicInteger;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge (ADR-0051 62): a Forge mod with a listener on Forge's {@code TagsUpdatedEvent}. MinecraftForge posts
 * that event only when a client gets the server's tags, so a server posts it to no one; the mod logs how often its
 * listener was called once the server has started. Where NeoForge has no client packet event to pass on as Forge's
 * (26.1 and 26.1.1), the pre-launch check leaves the mod out instead.
 */
@Mod(ForgeOnNeoForgeTagsUpdated.MOD_ID)
public final class ForgeOnNeoForgeTagsUpdated {

    static final String MOD_ID = "forge_on_neoforge_tags_updated";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private final AtomicInteger calls = new AtomicInteger();

    public ForgeOnNeoForgeTagsUpdated() {
        TagsUpdatedEvent.BUS.addListener(event -> calls.incrementAndGet());
        ServerStartedEvent.BUS.addListener(this::serverStarted);
        LOGGER.info("[{}] constructed", MOD_ID);
    }

    private void serverStarted(ServerStartedEvent event) {
        LOGGER.info("[{}] TagsUpdatedEvent listener calls on the server {}", MOD_ID, calls.get());
    }
}
