package com.example.plexus.showcase;

import dev.plexusmodloader.api.client.HudCanvas;
import dev.plexusmodloader.api.client.ModScreen;
import dev.plexusmodloader.api.client.ScreenBuilder;
import dev.plexusmodloader.api.client.TextInput;
import java.util.concurrent.atomic.AtomicBoolean;

/** A small mod screen: a greeting label, a name input, and a close button. */
final class ShowcaseScreen implements ModScreen {

    private final String greeting;
    private final AtomicBoolean firstFrame = new AtomicBoolean(true);
    private TextInput name;

    ShowcaseScreen(String greeting) {
        this.greeting = greeting;
    }

    @Override
    public String title() {
        return "Native Showcase";
    }

    @Override
    public void init(ScreenBuilder screen) {
        int centre = screen.width() / 2;
        screen.label(greeting, centre - screen.textWidth(greeting) / 2, 40, 0xFFFFFFFF);
        name = screen.textInput(centre - 100, 70, 200, "PlexusDev");
        screen.button("Close", centre - 50, 100, 100, 20, screen::close);
        NativeShowcaseMod.LOGGER.info(
                "[{}] Screen opened at {}x{}", NativeShowcaseMod.MOD_ID, screen.width(), screen.height());
    }

    @Override
    public void render(HudCanvas canvas) {
        if (firstFrame.compareAndSet(true, false)) {
            NativeShowcaseMod.LOGGER.info("[{}] Screen rendered", NativeShowcaseMod.MOD_ID);
        }
    }

    @Override
    public void onClosed() {
        NativeShowcaseMod.LOGGER.info(
                "[{}] Screen closed, name field was '{}'", NativeShowcaseMod.MOD_ID, name.value());
    }
}
