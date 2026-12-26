package com.example.plexus.showcase;

import dev.plexusmodloader.api.devtools.gametest.GameTestRegistrar;
import dev.plexusmodloader.api.devtools.gametest.TestArea;
import dev.plexusmodloader.api.entity.PlayerView;
import dev.plexusmodloader.api.event.EventRegistry;
import dev.plexusmodloader.api.event.chat.ChatEvents;
import java.util.Locale;
import java.util.Optional;

/** Server chat: a message that starts with "shout " is upper-cased, one with "spoiler" is dropped. */
final class ChatContent {

    /** The text the second listener saw for the last message, after the first one edited it. */
    private static volatile String lastSeenByLaterListener = "";

    private ChatContent() {}

    static void declare(EventRegistry events) {
        events.register(ChatEvents.MESSAGE, (sender, draft) -> {
            if (draft.text().startsWith("shout ")) {
                draft.replaceText(draft.text().substring("shout ".length()).toUpperCase(Locale.ROOT));
            } else if (draft.text().contains("spoiler")) {
                draft.cancel();
            }
        });
        // Registered after the first one: sees the edit, and is not called for a cancelled message.
        events.register(ChatEvents.MESSAGE, (sender, draft) -> lastSeenByLaterListener = draft.text());
        // System messages (command feedback, announcements): "announce " is upper-cased, "classified" is dropped.
        events.register(ChatEvents.SYSTEM_MESSAGE, (receiver, draft, overlay) -> {
            if (draft.text().startsWith("announce ")) {
                draft.replaceText(draft.text().substring("announce ".length()).toUpperCase(Locale.ROOT));
            } else if (draft.text().contains("classified")) {
                draft.cancel();
            }
        });
    }

    static void registerTests(GameTestRegistrar tests) {
        tests.register("chat_message_rewrite_and_cancel", 10, new TestArea(1, 1, 1), test -> {
            PlayerView player = test.createMockServerPlayer();
            Optional<String> plain = test.sendChat(player, "hello there");
            test.assertTrue(
                    plain.equals(Optional.of("hello there")), "a plain message is delivered as typed: " + plain);

            Optional<String> shouted = test.sendChat(player, "shout hello there");
            test.assertTrue(
                    shouted.equals(Optional.of("HELLO THERE")),
                    "the listener's text replaces the typed one: " + shouted);
            test.assertTrue(
                    lastSeenByLaterListener.equals("HELLO THERE"),
                    "the later listener saw the edited text: " + lastSeenByLaterListener);

            lastSeenByLaterListener = "untouched";
            Optional<String> dropped = test.sendChat(player, "a spoiler about the ending");
            test.assertTrue(dropped.isEmpty(), "a cancelled message is not delivered: " + dropped);
            test.assertTrue(
                    lastSeenByLaterListener.equals("untouched"),
                    "listeners after a cancel are not called: " + lastSeenByLaterListener);
            test.succeed();
        });

        tests.register("system_message_rewrite_and_cancel", 10, new TestArea(1, 1, 1), test -> {
            PlayerView player = test.createMockServerPlayer();
            test.assertTrue(
                    test.sendSystemMessage(player, "welcome", false).equals(Optional.of("welcome")),
                    "a plain system message is delivered as sent");
            Optional<String> shouted = test.sendSystemMessage(player, "announce the harvest", false);
            test.assertTrue(
                    shouted.equals(Optional.of("THE HARVEST")), "the listener's text replaces the message: " + shouted);
            Optional<String> overlay = test.sendSystemMessage(player, "announce action bar", true);
            test.assertTrue(
                    overlay.equals(Optional.of("ACTION BAR")), "an action bar message is rewritten too: " + overlay);
            test.assertTrue(
                    test.sendSystemMessage(player, "a classified note", false).isEmpty(),
                    "a cancelled system message is not delivered");
            test.succeed();
        });
    }
}
