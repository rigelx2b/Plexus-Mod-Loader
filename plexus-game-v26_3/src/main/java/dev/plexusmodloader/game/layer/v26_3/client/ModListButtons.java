package dev.plexusmodloader.game.layer.v26_3.client;

import dev.plexusmodloader.game.version.layer.ModListRows;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The button that opens Plexus Mod Loader's mod list ({@link PlexusModListScreen}), at the top left of the title screen
 * and at the top right of the host's own mods screen (NeoForge's and MinecraftForge's {@code ModListScreen}), under
 * every loader (ADR-0060). It is added from the client tick ({@link #onClientTick}) rather than by a transformation of
 * those screens, since the hosts patch the title screen and the host's mods screen is not in the game jar: once a tick,
 * when the screen showing lacks it (it is new, or rebuilt its widgets on a resize), the button is added again through
 * {@code Screen.addRenderableWidget}.
 *
 * <p>Thread: render thread.
 */
final class ModListButtons {

    private static final Logger LOGGER = LoggerFactory.getLogger("Plexus Mod Loader");
    /** The hosts' mods screens, by class name: NeoForge's and MinecraftForge's. */
    private static final Set<String> HOST_MOD_SCREENS =
            Set.of("net.neoforged.neoforge.client.gui.ModListScreen", "net.minecraftforge.client.gui.ModListScreen");

    private static final MethodHandle ADD_RENDERABLE_WIDGET;
    private static final AtomicBoolean REPORTED_TITLE = new AtomicBoolean();
    private static final AtomicBoolean REPORTED_HOST = new AtomicBoolean();

    static {
        try {
            MethodHandles.Lookup screen = MethodHandles.privateLookupIn(Screen.class, MethodHandles.lookup());
            ADD_RENDERABLE_WIDGET = screen.findVirtual(
                    Screen.class,
                    "addRenderableWidget",
                    MethodType.methodType(GuiEventListener.class, GuiEventListener.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static Screen lastScreen;
    private static Button lastButton;

    private ModListButtons() {}

    /** After each client tick: adds the button to the title screen or the host's mods screen when it lacks it. */
    static void onClientTick(Minecraft minecraft) {
        Screen screen = minecraft.gui.screen();
        if (screen == null || minecraft.gui.overlay() != null) {
            return;
        }
        boolean title = screen instanceof TitleScreen;
        boolean hostMods = !title && HOST_MOD_SCREENS.contains(screen.getClass().getName());
        if (!title && !hostMods) {
            return;
        }
        if (screen == lastScreen && screen.children().contains(lastButton)) {
            return;
        }
        String label = ModListRows.button(TitleScreenModCounts.translations());
        int buttonWidth = Math.max(80, minecraft.font.width(label) + 16);
        int x = title ? 4 : screen.width - buttonWidth - 4;
        Button button = Button.builder(
                        Component.literal(label), pressed -> minecraft.gui.setScreen(new PlexusModListScreen(screen)))
                .bounds(x, 4, buttonWidth, 20)
                .build();
        try {
            ADD_RENDERABLE_WIDGET.invoke(screen, button);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException("Screen.addRenderableWidget failed", e);
        }
        lastScreen = screen;
        lastButton = button;
        if ((title ? REPORTED_TITLE : REPORTED_HOST).compareAndSet(false, true)) {
            LOGGER.info(
                    "[Plexus Mod Loader] Mod list button added to the {}",
                    title
                            ? "title screen"
                            : "host's mods screen (" + screen.getClass().getName() + ")");
        }
    }
}
