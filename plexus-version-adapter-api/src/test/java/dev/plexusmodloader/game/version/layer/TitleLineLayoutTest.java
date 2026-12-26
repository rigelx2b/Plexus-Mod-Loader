package dev.plexusmodloader.game.version.layer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import dev.plexusmodloader.game.version.layer.TitleLineLayout.Box;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The title screen's lines beside its buttons; with the widths of the game's font. */
class TitleLineLayoutTest {

    private static final List<String> LINES =
            List.of("Forge mods: 42", "NeoForge mods: 7", "Not loaded: 2 (see logs/latest.log)");

    /** 854x480 at the game's scale of 2: the row of "Options..." is at 192, between the language button and the edge. */
    @Test
    void linesEndLeftOfTheButtonsOfASmallWindow() {
        List<Box> buttons = List.of(
                new Box(4, 4, 80, 20),
                new Box(113, 108, 200, 20),
                new Box(113, 132, 200, 20),
                new Box(113, 156, 98, 20),
                new Box(89, 192, 20, 20),
                new Box(113, 192, 98, 20));

        List<String> rows = fit(LINES, 2, 230, buttons);

        assertEquals(List.of("Forge mods: 42", "NeoForge mods: 7", "Not loaded: 2", "(see", "logs/latest.log)"), rows);
        for (int i = 0; i < rows.size(); i++) {
            int y = 230 - (2 + rows.size() - 1 - i) * 10;
            int right = 2 + width(rows.get(i));
            for (Box box : buttons) {
                boolean sameRow = box.y() < y + 9 && y < box.y() + box.height();
                assertFalse(sameRow && right > box.x() + 1, rows.get(i) + " runs into " + box);
            }
        }
    }

    @Test
    void linesUnderOrAwayFromTheButtonsStayWhole() {
        List<Box> buttons = List.of(new Box(116, 199, 20, 20), new Box(140, 199, 98, 20));

        assertEquals(LINES, fit(LINES, 2, 1000, buttons));
        assertEquals(LINES, fit(LINES, 2, 230, List.of()));
        // The lowest line is under the buttons, the others beside them.
        assertEquals(LINES, fit(LINES, 3, 260, buttons));
    }

    @Test
    void aWordThatIsTooLongStaysWhole() {
        assertEquals(LINES, fit(LINES, 2, 230, List.of(new Box(10, 0, 20, 240))));
    }

    private static List<String> fit(List<String> lines, int rowsBelow, int bottomY, List<Box> boxes) {
        return TitleLineLayout.fit(lines, rowsBelow, bottomY, 9, boxes, TitleLineLayoutTest::width);
    }

    /** As the game's font: most characters are 6 wide with the empty pixel after them. */
    private static int width(String text) {
        return text.chars()
                .map(letter -> switch (letter) {
                    case '.', ':', 'i' -> 2;
                    case 'l' -> 3;
                    case ' ', 't' -> 4;
                    case '(', ')', 'f' -> 5;
                    default -> 6;
                })
                .sum();
    }
}
