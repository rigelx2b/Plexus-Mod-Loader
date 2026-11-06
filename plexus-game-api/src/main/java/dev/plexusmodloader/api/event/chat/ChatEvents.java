package dev.plexusmodloader.api.event.chat;

import dev.plexusmodloader.api.event.EventKey;
import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;

/** Events about the server's chat. */
@ApiStability(StabilityLevel.PREVIEW)
public final class ChatEvents {

    /**
     * A player sent a chat message and the server is about to deliver it. Fired on the server thread for messages
     * players type in chat (not for commands, {@code /say}, or messages mods send), so listeners can filter, rewrite, or
     * drop them. Fabric API: {@code ServerMessageEvents.ALLOW_CHAT_MESSAGE} and {@code CHAT_MESSAGE}; NeoForge:
     * {@code ServerChatEvent}.
     *
     * <p>Listeners run in registration order and see the text earlier listeners set; once one cancels the draft, the
     * rest are skipped. See {@link ChatDraft}.
     */
    public static final EventKey<ChatMessageListener> MESSAGE =
            EventKey.of("plexus:chat/message", ChatMessageListener.class);

    private ChatEvents() {}
}
