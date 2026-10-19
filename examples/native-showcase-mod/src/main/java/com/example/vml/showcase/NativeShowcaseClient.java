package com.example.vml.showcase;

import dev.voidmodloader.api.client.ClientEvents;
import dev.voidmodloader.api.client.ClientRegistrar;
import dev.voidmodloader.api.client.KeyBinding;
import dev.voidmodloader.api.client.KeyCodes;
import dev.voidmodloader.api.lifecycle.ClientModInitializer;
import dev.voidmodloader.api.lifecycle.ModContext;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Client side of the showcase: a key binding, a HUD layer, and the greeting handler. */
public final class NativeShowcaseClient implements ClientModInitializer {

    @Override
    public void onInitializeClient(ModContext mod) {
        ClientRegistrar client = mod.client();
        KeyBinding showInfo = client.keyBinding("show_info", KeyCodes.K);
        AtomicBoolean firstFrame = new AtomicBoolean(true);
        client.hudLayer("status", canvas -> {
            String text = "Native Showcase";
            canvas.fill(2, 2, 6 + canvas.textWidth(text), 14, 0x80000000);
            canvas.drawText(text, 4, 4, 0xFFFFD54F);
            if (firstFrame.compareAndSet(true, false)) {
                NativeShowcaseMod.LOGGER.info(
                        "[{}] HUD layer drew on a {}x{} screen",
                        NativeShowcaseMod.MOD_ID,
                        canvas.width(),
                        canvas.height());
            }
        });
        AtomicBoolean ridingReported = new AtomicBoolean();
        mod.events().register(ClientEvents.TICK, view -> {
            view.player().flatMap(player -> player.vehicle()).ifPresent(vehicle -> {
                if (ridingReported.compareAndSet(false, true)) {
                    NativeShowcaseMod.LOGGER.info(
                            "[{}] Client sees the player riding {}", NativeShowcaseMod.MOD_ID, vehicle.type());
                }
            });
            if (showInfo.consumeClick()) {
                view.showActionBar("Native Showcase: key binding works");
            }
        });
        // The greeting opens a screen on the next tick, where a client view is available; the
        // screen closes itself after 40 ticks so automated runs continue.
        // After that the client asks the server to open the grinder's laid-out menu, and closes it
        // after another 40 ticks.
        AtomicReference<String> pendingGreeting = new AtomicReference<>();
        AtomicInteger screenTicks = new AtomicInteger(-1);
        mod.events().register(ClientEvents.TICK, view -> {
            String greeting = pendingGreeting.getAndSet(null);
            if (greeting != null) {
                view.openScreen(new ShowcaseScreen(greeting));
                screenTicks.set(0);
            } else if (screenTicks.get() >= 0) {
                int ticks = screenTicks.incrementAndGet();
                if (ticks == 40) {
                    view.closeScreen();
                    NativeShowcaseMod.greetings.sendToServer("open grinder");
                } else if (ticks == 80) {
                    NativeShowcaseMod.LOGGER.info(
                            "[{}] Closing the grinder menu (screen open: {})",
                            NativeShowcaseMod.MOD_ID,
                            view.isScreenOpen());
                    view.closeScreen();
                    screenTicks.set(-1);
                }
            }
        });
        NativeShowcaseMod.greetings.onClientReceive(message -> {
            pendingGreeting.set(message);
            NativeShowcaseMod.LOGGER.info("[{}] Client received greeting: {}", NativeShowcaseMod.MOD_ID, message);
            NativeShowcaseMod.greetings.sendToServer("thanks");
        });
    }
}
