package dev.plexusmodloader.game.layer.v1_20_1.client;

import dev.plexusmodloader.game.layer.v1_20_1.LayerState;
import dev.plexusmodloader.game.version.layer.GameLayerContext;
import dev.plexusmodloader.game.version.layer.LoadedModCounts;
import dev.plexusmodloader.game.version.layer.ModListRows;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Plexus Mod Loader's mod list (ADR-0060): every mod of this launch whatever its loader, with its loader, version and
 * whether it runs, and for the mods that do not, their code and a one-line reason ({@link ModListRows}). Opened from
 * the title screen's and the host's mods screen's button ({@link ModListButtons}) and from the notice of mods that are
 * not loaded; Done or Esc goes back. The rows wrap to the window's width, and the mouse wheel or the arrow buttons
 * scroll them.
 *
 * <p>Thread: render thread.
 */
final class PlexusModListScreen extends Screen {

    private static final Logger LOGGER = LoggerFactory.getLogger("Plexus Mod Loader");
    private static final int HEADING_COLOUR = 0xFFFFE08A;
    private static final int TEXT_COLOUR = 0xFFFFFFFF;
    private static final int NOT_LOADED_COLOUR = 0xFFFF7A7A;
    private static final int LOADED_COLOUR = 0xFF6EE06E;
    private static final int GREY = 0xFFA8A8A8;
    private static final int LINE_STEP = 11;
    private static final int INDENT = 12;

    /** One line on the screen: a loader badge, the text, and a status on the right, each maybe empty. */
    private record Line(
            int x,
            FormattedCharSequence badge,
            int badgeColour,
            FormattedCharSequence text,
            int textColour,
            FormattedCharSequence status,
            int statusColour) {}

    private final Screen previous;
    private final LoadedModCounts counts;
    private final Function<String, String> translations;
    private final List<Line> lines = new ArrayList<>();
    private String summary = "";
    private int left;
    private int contentWidth;
    private int listTop;
    private int visibleLines;
    private int scroll;
    private Button up;
    private Button down;

    PlexusModListScreen(Screen previous) {
        super(Component.literal(ModListRows.title(TitleScreenModCounts.translations())));
        this.previous = previous;
        this.counts = LayerState.context().map(GameLayerContext::modCounts).orElse(LoadedModCounts.NONE);
        this.translations = TitleScreenModCounts.translations();
        LOGGER.info("[Plexus Mod Loader] Mod list opened: {}", ModListRows.summary(counts, translations));
    }

    @Override
    protected void init() {
        summary = ModListRows.summary(counts, translations);
        contentWidth = Math.min(width - 16, 440);
        left = (width - contentWidth) / 2;
        listTop = 34;
        int listBottom = height - 30;
        visibleLines = Math.max(1, (listBottom - listTop) / LINE_STEP);
        layout();
        scroll = Math.max(0, Math.min(scroll, lines.size() - visibleLines));
        int doneWidth = Math.min(150, width - 60);
        int buttonsY = height - 25;
        up = addRenderableWidget(Button.builder(Component.literal("^"), button -> scrollBy(-visibleLines + 1))
                .bounds(width / 2 - doneWidth / 2 - 24, buttonsY, 20, 20)
                .build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
                .bounds(width / 2 - doneWidth / 2, buttonsY, doneWidth, 20)
                .build());
        down = addRenderableWidget(Button.builder(Component.literal("v"), button -> scrollBy(visibleLines - 1))
                .bounds(width / 2 + doneWidth / 2 + 4, buttonsY, 20, 20)
                .build());
        updateButtons();
    }

    /** Wraps the rows into lines that fit {@link #contentWidth}. */
    private void layout() {
        lines.clear();
        boolean first = true;
        for (ModListRows.Row row : ModListRows.rows(counts, translations)) {
            int x = left + row.indent() * INDENT;
            int room = Math.max(40, contentWidth - row.indent() * INDENT);
            switch (row.kind()) {
                case HEADING -> {
                    if (!first) {
                        lines.add(new Line(x, empty(), 0, empty(), 0, empty(), 0));
                    }
                    lines.add(new Line(x, empty(), 0, text(row.text()), HEADING_COLOUR, empty(), 0));
                }
                case DETAIL -> {
                    for (FormattedCharSequence part : font.split(Component.literal(row.text()), room)) {
                        lines.add(new Line(x, empty(), 0, part, GREY, empty(), 0));
                    }
                }
                default -> {
                    String badge = row.loader().isEmpty() ? "" : "[" + row.loader() + "] ";
                    int badgeWidth = font.width(badge);
                    int statusWidth = font.width(row.status());
                    int textRoom = Math.max(30, room - badgeWidth - statusWidth - 6);
                    int textColour = switch (row.kind()) {
                        case NOT_LOADED -> NOT_LOADED_COLOUR;
                        case LEFT_OUT -> GREY;
                        default -> TEXT_COLOUR;
                    };
                    int statusColour = switch (row.kind()) {
                        case NOT_LOADED -> NOT_LOADED_COLOUR;
                        case LOADED -> LOADED_COLOUR;
                        default -> GREY;
                    };
                    List<FormattedCharSequence> parts = font.split(Component.literal(row.text()), textRoom);
                    for (int i = 0; i < parts.size(); i++) {
                        lines.add(new Line(
                                i == 0 ? x : x + badgeWidth,
                                i == 0 ? text(badge) : empty(),
                                loaderColour(row.loader()),
                                parts.get(i),
                                textColour,
                                i == 0 ? text(row.status()) : empty(),
                                statusColour));
                    }
                }
            }
            first = false;
        }
    }

    private void scrollBy(int delta) {
        scroll = Math.max(0, Math.min(scroll + delta, lines.size() - visibleLines));
        updateButtons();
    }

    private void updateButtons() {
        if (up != null && down != null) {
            up.active = scroll > 0;
            down.active = scroll + visibleLines < lines.size();
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double vertical) {
        if (vertical != 0) {
            scrollBy(vertical > 0 ? -3 : 3);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, vertical);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 8, HEADING_COLOUR);
        graphics.drawCenteredString(font, Component.literal(summary), width / 2, 20, GREY);
        int y = listTop;
        for (int i = scroll; i < Math.min(lines.size(), scroll + visibleLines); i++) {
            Line line = lines.get(i);
            graphics.drawString(font, line.badge(), line.x(), y, line.badgeColour(), true);
            graphics.drawString(font, line.text(), line.x() + font.width(line.badge()), y, line.textColour(), true);
            int statusWidth = font.width(line.status());
            if (statusWidth > 0) {
                graphics.drawString(
                        font, line.status(), left + contentWidth - statusWidth, y, line.statusColour(), true);
            }
            y += LINE_STEP;
        }
    }

    @Override
    public void onClose() {
        minecraft.setScreen(previous);
    }

    private static FormattedCharSequence text(String text) {
        return Component.literal(text).getVisualOrderText();
    }

    private static FormattedCharSequence empty() {
        return FormattedCharSequence.EMPTY;
    }

    private static int loaderColour(String loader) {
        return switch (loader) {
            case "Plexus" -> 0xFF7FD4FF;
            case "Fabric" -> 0xFFE3D3A8;
            case "Quilt" -> 0xFFC79BFF;
            case "Forge" -> 0xFF9DB3D6;
            case "NeoForge" -> 0xFFFFA866;
            default -> GREY;
        };
    }
}
