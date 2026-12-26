package dev.plexusmodloader.game.version.layer;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Breaks the lines at the bottom left of the title screen ({@link ModCountLines}) so that they do not run into its
 * buttons. The lines stand on rows counted up from the bottom of the screen; in a small window the rows above the version
 * text are beside the buttons, and only the space left of them is free.
 *
 * <p>Thread: any; no state.
 */
@ApiStability(StabilityLevel.INTERNAL)
public final class TitleLineLayout {

    /** Where the game and the host loaders start the lines, from the left edge. */
    static final int LEFT = 2;

    /** A button on the screen, in the screen's units. */
    public record Box(int x, int y, int width, int height) {}

    private TitleLineLayout() {}

    /**
     * {@code lines}, each broken at its spaces into as many rows as it needs to end left of {@code boxes}. A line that
     * does not fit even so, because one word is too long, stays whole.
     *
     * @param lines the lines, top to bottom
     * @param rowsBelow how many rows of other text are under them
     * @param bottomY the y of the lowest row
     * @param lineHeight the font's line height; rows are one more apart, as in the game
     * @param width the width of a text, with the font's one empty pixel after it
     * @return the rows, top to bottom
     */
    public static List<String> fit(
            List<String> lines,
            int rowsBelow,
            int bottomY,
            int lineHeight,
            List<Box> boxes,
            ToIntFunction<String> width) {
        List<String> rows = new ArrayList<>();
        for (String line : lines.reversed()) {
            int first = rowsBelow + rows.size();
            List<String> broken = List.of(line);
            int words = line.split(" ").length;
            for (int count = 1; count <= words; count++) {
                int[] free = new int[count];
                for (int i = 0; i < count; i++) {
                    int y = bottomY - (first + count - 1 - i) * (lineHeight + 1);
                    free[i] = free(y, lineHeight, boxes);
                }
                List<String> parts = breakInto(line, free, width);
                if (!parts.isEmpty()) {
                    broken = parts;
                    break;
                }
            }
            rows.addAll(broken.reversed());
        }
        return List.copyOf(rows.reversed());
    }

    /** The width free right of {@link #LEFT} in the row at {@code y}. */
    private static int free(int y, int lineHeight, List<Box> boxes) {
        int free = Integer.MAX_VALUE;
        for (Box box : boxes) {
            if (box.y() < y + lineHeight && y < box.y() + box.height()) {
                free = Math.min(free, box.x() - LEFT);
            }
        }
        return free;
    }

    /** {@code line} in exactly as many rows as {@code free} has widths; empty when it does not fit. */
    private static List<String> breakInto(String line, int[] free, ToIntFunction<String> width) {
        List<String> parts = new ArrayList<>();
        String part = "";
        for (String word : line.split(" ")) {
            String longer = part.isEmpty() ? word : part + " " + word;
            if (width.applyAsInt(longer) - 1 <= free[parts.size()]) {
                part = longer;
                continue;
            }
            parts.add(part);
            if (part.isEmpty() || parts.size() == free.length || width.applyAsInt(word) - 1 > free[parts.size()]) {
                return List.of();
            }
            part = word;
        }
        parts.add(part);
        return parts.size() == free.length ? parts : List.of();
    }
}
