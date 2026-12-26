package dev.plexusmodloader.game.layer.v1_21_1.client;

import dev.plexusmodloader.game.layer.v1_21_1.LayerState;
import dev.plexusmodloader.game.version.layer.GameLayerContext;
import dev.plexusmodloader.game.version.layer.LoadedModCounts;
import dev.plexusmodloader.game.version.layer.ModCountLines;
import dev.plexusmodloader.game.version.layer.TitleLineLayout;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.locale.Language;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * How many mods each loader loaded, at the bottom left of the title screen, above the version text ({@link
 * ModCountLines}). The rule {@code plexus:client_title_mod_counts} redirects the title screen's one call that draws the
 * version text to {@link #onVersionText}; under MinecraftForge, whose patch draws its own branding there instead, the
 * Forge bridge draws {@link #lines()} above Forge's lines (through {@code GameLayer.brandingLines()}).
 *
 * <p>Texts: the game's current language first ({@link Language}, so a resource pack can change them), then Plexus Mod
 * Loader's own file for the selected language over its English one. The lines are worked out again when the language
 * changes (a new {@link Language} after the resource reload, or another selected code).
 *
 * <p>Thread: render thread.
 */
public final class TitleScreenModCounts {

    private static final Logger LOGGER = LoggerFactory.getLogger("Plexus Mod Loader");
    private static final AtomicBoolean REPORTED = new AtomicBoolean();

    /** The lines for one language. */
    private record Translated(Language language, String languageCode, List<String> lines) {}

    private static volatile Translated translated;

    private TitleScreenModCounts() {}

    /**
     * Replaces {@code TitleScreen.extractRenderState}'s call {@code graphics.drawString(font, versionText, x, y, color)}:
     * draws that line, then the mod counts above it, one line each, with the same x, font and color (which carries the
     * screen's fade), stepping up by the font's line height plus one, as the version text sits above the screen's edge.
     */
    public static int onVersionText(GuiGraphics graphics, Font font, String text, int x, int y, int color) {
        int result = graphics.drawString(font, text, x, y, color);
        List<String> lines = fitted(lines(), 1, y);
        int step = font.lineHeight + 1;
        for (int i = 0; i < lines.size(); i++) {
            graphics.drawString(font, lines.get(i), x, y - (lines.size() - i) * step, color);
        }
        if (!lines.isEmpty() && REPORTED.compareAndSet(false, true)) {
            List<String> reported = lines();
            LOGGER.info(
                    "[Plexus Mod Loader] Title screen: {} line(s) of mod counts drawn above the version text: {}",
                    reported.size(),
                    String.join(" | ", reported));
        }
        return result;
    }

    /**
     * {@link #lines()} as rows that end left of the title screen's buttons, for a loader that draws them above {@code
     * rowsBelow} rows of its own.
     */
    public static List<String> rows(int rowsBelow) {
        Screen screen = Minecraft.getInstance().screen;
        return screen == null ? lines() : fitted(lines(), rowsBelow, screen.height - 10);
    }

    /** {@code lines} broken where the title screen's buttons are in the way; as they are on another screen. */
    private static List<String> fitted(List<String> lines, int rowsBelow, int bottomY) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!(minecraft.screen instanceof TitleScreen screen)) {
            return lines;
        }
        List<TitleLineLayout.Box> buttons = new ArrayList<>();
        for (GuiEventListener child : screen.children()) {
            if (child instanceof AbstractWidget widget && widget.visible) {
                buttons.add(
                        new TitleLineLayout.Box(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight()));
            }
        }
        Font font = minecraft.font;
        return TitleLineLayout.fit(lines, rowsBelow, bottomY, font.lineHeight, buttons, font::width);
    }

    /** The lines in the game's current language, top to bottom; empty when no mod is loaded. */
    public static List<String> lines() {
        LoadedModCounts counts =
                LayerState.context().map(GameLayerContext::modCounts).orElse(LoadedModCounts.NONE);
        if (counts.equals(LoadedModCounts.NONE)) {
            return List.of();
        }
        Language language = Language.getInstance();
        String languageCode = Minecraft.getInstance().getLanguageManager().getSelected();
        Translated current = translated;
        if (current == null
                || current.language() != language
                || !current.languageCode().equals(languageCode)) {
            Map<String, String> bundled = bundledTexts(languageCode);
            current = new Translated(
                    language,
                    languageCode,
                    ModCountLines.lines(
                            counts, key -> language.has(key) ? language.getOrDefault(key) : bundled.get(key)));
            translated = current;
        }
        return current.lines();
    }

    /**
     * The text of one of Plexus Mod Loader's keys in the game's current language (so a resource pack can change it),
     * else in Plexus Mod Loader's own file for the selected language over its English one; {@code null} for none.
     */
    static Function<String, String> translations() {
        Language language = Language.getInstance();
        Map<String, String> bundled =
                bundledTexts(Minecraft.getInstance().getLanguageManager().getSelected());
        return key -> language.has(key) ? language.getOrDefault(key) : bundled.get(key);
    }

    /** Plexus Mod Loader's own texts for {@code languageCode}, over its English ones; English for a language it has no file for. */
    static Map<String, String> bundledTexts(String languageCode) {
        Map<String, String> texts = new HashMap<>();
        readBundled(ModCountLines.DEFAULT_LANGUAGE, texts);
        if (!languageCode.equals(ModCountLines.DEFAULT_LANGUAGE)) {
            readBundled(languageCode, texts);
        }
        return texts;
    }

    private static void readBundled(String languageCode, Map<String, String> texts) {
        Optional<InputStream> file = ModCountLines.bundledLanguage(languageCode);
        if (file.isEmpty()) {
            return;
        }
        try (InputStream in = file.get()) {
            Language.loadFromJson(in, texts::put);
        } catch (IOException e) {
            throw new UncheckedIOException("Plexus Mod Loader's language file " + languageCode + " cannot be read", e);
        }
    }
}
