package com.example.plexus.showcase;

import dev.plexusmodloader.api.devtools.gametest.GameTestRegistrar;
import dev.plexusmodloader.api.devtools.gametest.TestArea;
import dev.plexusmodloader.api.entity.PlayerView;
import dev.plexusmodloader.api.event.EventRegistry;
import dev.plexusmodloader.api.event.EventResult;
import dev.plexusmodloader.api.event.entity.EntityEvents;
import dev.plexusmodloader.api.event.player.PlayerEvents;
import dev.plexusmodloader.api.world.BlockPos;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Sleeping and gliding: the switches below let a game test deny a bed or a glide and watch the events. */
final class SleepContent {

    private static volatile boolean denySleeping;
    private static volatile boolean denyGliding;
    private static final List<BlockPos> SLEEP_ASKED = Collections.synchronizedList(new ArrayList<>());
    private static final List<BlockPos> STARTED = Collections.synchronizedList(new ArrayList<>());
    private static final List<BlockPos> STOPPING = Collections.synchronizedList(new ArrayList<>());
    private static volatile int glideAsked;

    private SleepContent() {}

    static void declare(EventRegistry events) {
        events.register(PlayerEvents.ALLOW_SLEEPING, (player, bed) -> {
            SLEEP_ASKED.add(bed);
            return denySleeping ? EventResult.DENY : EventResult.PASS;
        });
        events.register(EntityEvents.STARTED_SLEEPING, (entity, bed) -> STARTED.add(bed));
        events.register(EntityEvents.STOPPING_SLEEP, (entity, bed) -> STOPPING.add(bed));
        events.register(PlayerEvents.ALLOW_FALL_FLYING, player -> {
            glideAsked++;
            return denyGliding ? EventResult.DENY : EventResult.PASS;
        });
    }

    static void registerTests(GameTestRegistrar tests) {
        tests.register("sleep_events_deny_and_report", 40, new TestArea(3, 3, 3), test -> {
            // A bed facing north: the foot is at z=2 and the head at z=1. The head is the position the game uses.
            BlockPos foot = BlockPos.of(1, 1, 2);
            BlockPos head = BlockPos.of(1, 1, 1);
            BlockPos absoluteFoot = test.absolute(foot);
            BlockPos absoluteHead = test.absolute(head);
            test.runCommand("setblock " + absoluteFoot.x() + " " + absoluteFoot.y() + " " + absoluteFoot.z()
                    + " minecraft:red_bed[facing=north,part=foot]");
            test.runCommand("setblock " + absoluteHead.x() + " " + absoluteHead.y() + " " + absoluteHead.z()
                    + " minecraft:red_bed[facing=north,part=head]");
            test.runCommand("time set 18000");
            SLEEP_ASKED.clear();
            STARTED.clear();
            STOPPING.clear();

            // The game works out whether it is dark outside once per tick, so the new time needs a few ticks.
            test.runAfter(5, () -> {
                // Teleporting needs a connection; the player leaves again before this function returns.
                PlayerView player = test.createConnectedMockPlayer();
                player.teleport(absoluteHead.x() + 0.5, absoluteHead.y(), absoluteHead.z() + 0.5);

                denySleeping = true;
                try {
                    test.useBlock(head, player);
                } finally {
                    denySleeping = false;
                }
                test.assertTrue(
                        SLEEP_ASKED.contains(absoluteHead), "ALLOW_SLEEPING was asked about the bed: " + SLEEP_ASKED);
                test.assertTrue(STARTED.isEmpty(), "a denied bed does not start sleeping: " + STARTED);

                test.useBlock(head, player);
                test.assertTrue(STARTED.contains(absoluteHead), "STARTED_SLEEPING named the bed: " + STARTED);
                test.assertTrue(STOPPING.isEmpty(), "nobody woke up yet: " + STOPPING);

                test.wakeUp(player);
                test.assertTrue(STOPPING.contains(absoluteHead), "STOPPING_SLEEP named the bed: " + STOPPING);
                test.disconnect(player);
                test.succeed();
            });
        });

        tests.register("fall_flying_event_can_deny", 20, new TestArea(2, 2, 2), test -> {
            glideAsked = 0;
            denyGliding = false;
            test.assertTrue(test.startGliding(test.createMockServerPlayer()), "a player with an elytra starts gliding");
            test.assertTrue(glideAsked == 1, "ALLOW_FALL_FLYING was asked once: " + glideAsked);

            denyGliding = true;
            try {
                test.assertTrue(
                        !test.startGliding(test.createMockServerPlayer()),
                        "a denying listener keeps the player on foot");
            } finally {
                denyGliding = false;
            }
            test.assertTrue(glideAsked == 2, "ALLOW_FALL_FLYING was asked again: " + glideAsked);
            test.succeed();
        });
    }
}
