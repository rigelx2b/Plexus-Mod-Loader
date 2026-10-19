package com.example.vml.showcase;

import dev.voidmodloader.api.client.ClientEvents;
import dev.voidmodloader.api.client.ClientRegistrar;
import dev.voidmodloader.api.client.KeyBinding;
import dev.voidmodloader.api.client.KeyCodes;
import dev.voidmodloader.api.lifecycle.ClientModInitializer;
import dev.voidmodloader.api.lifecycle.ModContext;
import java.util.concurrent.atomic.AtomicBoolean;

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
        mod.events().register(ClientEvents.TICK, view -> {
            if (showInfo.consumeClick()) {
                view.showActionBar("Native Showcase: key binding works");
            }
        });
        NativeShowcaseMod.greetings.onClientReceive(message -> {
            NativeShowcaseMod.LOGGER.info("[{}] Client received greeting: {}", NativeShowcaseMod.MOD_ID, message);
            NativeShowcaseMod.greetings.sendToServer("thanks");
        });
    }
}
