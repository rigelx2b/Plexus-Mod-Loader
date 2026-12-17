package com.example.neoforgesession;

import com.mojang.blaze3d.pipeline.RenderTarget;
import java.lang.reflect.Field;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.LoadingErrorScreen;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Test mod, the NeoForge counterpart of {@code fabric-client-session} (NeoForge mods do not run together with Fabric
 * mods, ADR-0026): plays 200 client ticks ({@code -Dneoforge_client_session.ticks}) in the world, then leaves it with "Save and Quit to Title", stays
 * on the title screen for {@value #TITLE_TICKS} ticks (so runs also draw the title screen, where Plexus Mod Loader shows
 * the mod counts per loader) and stops the client. Written with NeoForge's own events only.
 *
 * <p>If opening the world asks for a backup first (a world with mod data packs on Minecraft 26.1), it answers as a
 * player who joins without one. If NeoForge shows its mod loading screen with warnings only (no errors), it logs them and
 * proceeds, as a player clicks "Proceed"; with errors it leaves the screen, as NeoForge offers no way on.
 *
 * <p>With {@code -Dneoforge_client_session.titleScreenshot=true} it saves {@code screenshots/title.png} back on the title
 * screen (or whatever screen is over it, such as Plexus Mod Loader's notice of mods not loaded). That notice it closes
 * a little later, as a player presses its button, so the title screen shows before the client stops.
 */
@Mod(value = NeoForgeClientSession.MOD_ID, dist = Dist.CLIENT)
public final class NeoForgeClientSession {

    static final String MOD_ID = "neoforge_client_session";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    private static final int TICKS = Integer.getInteger("neoforge_client_session.ticks", 200);
    private static final int TITLE_TICKS = 40;
    private static final boolean TITLE_SCREENSHOT = Boolean.getBoolean("neoforge_client_session.titleScreenshot");

    private int ticks;
    private boolean leaving;
    private int titleTicks;
    private boolean stopped;
    private boolean answeredBackup;
    private boolean answeredWarnings;
    private Screen notice;

    public NeoForgeClientSession() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick());
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Init.Post.class, this::screenOpened);
        LOGGER.info("[{}] waiting for the world", MOD_ID);
    }

    private void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (!leaving) {
            if (minecraft.level != null && minecraft.player != null && ++ticks == TICKS) {
                leaving = true;
                LOGGER.info("[{}] {} client ticks in the world; save and quit", MOD_ID, TICKS);
                // The pause menu's "Save and Quit to Title": saves the integrated server, then opens the title screen.
                minecraft.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE);
            }
        } else if (!stopped && minecraft.level == null && ++titleTicks == TITLE_TICKS / 2 && TITLE_SCREENSHOT) {
            screenshot(minecraft, "title.png");
        } else if (!stopped && minecraft.level == null && titleTicks == TITLE_TICKS / 2 + 5 && notice != null) {
            LOGGER.info("[{}] closing Plexus Mod Loader's notice of mods not loaded, as a player would", MOD_ID);
            notice.onClose();
            notice = null;
        } else if (!stopped && minecraft.level == null && titleTicks == TITLE_TICKS) {
            stopped = true;
            LOGGER.info("[{}] left the saved world; stopping the client", MOD_ID);
            minecraft.stop();
        }
    }

    private static void screenshot(Minecraft minecraft, String name) {
        Screenshot.grab(minecraft.gameDirectory, name, renderTarget(minecraft), 1, message -> {});
        LOGGER.info("[{}] screenshot {}", MOD_ID, name);
    }

    /** The game's main render target: a method of Minecraft on 26.2, of its game renderer on 26.3. */
    private static RenderTarget renderTarget(Minecraft minecraft) {
        try {
            return (RenderTarget)
                    Minecraft.class.getMethod("getMainRenderTarget").invoke(minecraft);
        } catch (NoSuchMethodException e) {
            try {
                return (RenderTarget) minecraft
                        .gameRenderer
                        .getClass()
                        .getMethod("mainRenderTarget")
                        .invoke(minecraft.gameRenderer);
            } catch (ReflectiveOperationException inner) {
                throw new IllegalStateException("no main render target on this Minecraft version", inner);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot read the main render target", e);
        }
    }

    private void screenOpened(ScreenEvent.Init.Post event) {
        if (event.getScreen().getClass().getSimpleName().equals("NotLoadedModsScreen")) {
            notice = event.getScreen();
        }
        if (!answeredWarnings && event.getScreen() instanceof LoadingErrorScreen loading) {
            answeredWarnings = true;
            proceedPastWarnings(loading);
            return;
        }
        if (answeredBackup || !(event.getScreen() instanceof BackupConfirmScreen screen)) {
            return;
        }
        answeredBackup = true;
        LOGGER.info(
                "[{}] the world asks for a backup before loading ({}); joining without one",
                MOD_ID,
                screen.getTitle().getString());
        BackupConfirmScreen.Listener proceed = proceedListener(screen);
        // After this screen is set: proceeding opens the next one.
        Minecraft.getInstance().execute(() -> proceed.proceed(false, false));
    }

    /**
     * NeoForge's loading screen with only warnings has a "Proceed" button that runs the next screen task; this does the
     * same. NeoForge's module is automatic, so its private fields are open to reflection.
     */
    private static void proceedPastWarnings(LoadingErrorScreen screen) {
        try {
            List<?> errors =
                    (List<?>) field(LoadingErrorScreen.class, "modLoadErrors").get(screen);
            List<?> warnings =
                    (List<?>) field(LoadingErrorScreen.class, "modLoadWarnings").get(screen);
            LOGGER.info(
                    "[{}] NeoForge's loading screen: {} error(s), {} warning(s): {}",
                    MOD_ID,
                    errors.size(),
                    warnings.size(),
                    warnings);
            if (!errors.isEmpty()) {
                return;
            }
            Runnable next =
                    (Runnable) field(LoadingErrorScreen.class, "nextScreenTask").get(screen);
            LOGGER.info("[{}] proceeding past the warnings, as a player does", MOD_ID);
            Minecraft.getInstance().execute(next);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("NeoForge's LoadingErrorScreen cannot be read", e);
        }
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    /** The screen's protected {@code onProceed}; the game's module is automatic, so it is open to reflection. */
    private static BackupConfirmScreen.Listener proceedListener(BackupConfirmScreen screen) {
        try {
            Field field = BackupConfirmScreen.class.getDeclaredField("onProceed");
            field.setAccessible(true);
            return (BackupConfirmScreen.Listener) field.get(screen);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("BackupConfirmScreen.onProceed cannot be read", e);
        }
    }
}
