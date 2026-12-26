package net.fabricmc.fabric.api.client.screen.v1;

import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/** Compile-time stand-in for Fabric API's {@code ScreenEvents}; never packaged. */
public final class ScreenEvents {

    public static final Event<AfterInit> AFTER_INIT = null;

    private ScreenEvents() {}

    public static Event<AfterExtract> afterExtract(Screen screen) {
        throw new UnsupportedOperationException("stub");
    }

    /** After a screen is initialised. */
    @FunctionalInterface
    public interface AfterInit {
        void afterInit(Minecraft client, Screen screen, int scaledWidth, int scaledHeight);
    }

    /** After a screen's render state is extracted. */
    @FunctionalInterface
    public interface AfterExtract {
        void afterExtract(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float tickProgress);
    }
}
