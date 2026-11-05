package dev.plexusmodloader.installer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.installer.InstallerWindow.Language;
import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.Optional;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

/** The picker's behaviour without a window: Swing components can be built and driven headless. */
class VersionPickerTest {

    private static final List<String> OFFERED =
            List.of("1.20.1", "1.20.4", "1.21.1", "1.21.11", "26.1", "26.1.1", "26.1.2", "26.2", "26.3");

    private interface Check {
        void run(VersionPicker picker);
    }

    private static void onPicker(Language language, Check check)
            throws InterruptedException, InvocationTargetException {
        System.setProperty("java.awt.headless", "true");
        SwingUtilities.invokeAndWait(() ->
                check.run(new VersionPicker(new VersionFilter(OFFERED, "26.3"), InstallerWindow.texts(language))));
    }

    @Test
    void startsOnTheDefaultVersion() throws Exception {
        onPicker(Language.ENGLISH, picker -> assertEquals(Optional.of("26.3"), picker.selectedVersion()));
    }

    @Test
    void typingNarrowsTheListAndSelectsTheBestMatch() throws Exception {
        onPicker(Language.KOREAN, picker -> {
            picker.setQuery("1.21");
            assertEquals(Optional.of("1.21.11"), picker.selectedVersion());
            picker.setQuery("1.20.4");
            assertEquals(Optional.of("1.20.4"), picker.selectedVersion());
        });
    }

    @Test
    void theChoiceStaysWhileItStillMatches() throws Exception {
        onPicker(Language.ENGLISH, picker -> {
            picker.select("26.1.1");
            picker.setQuery("26.1");
            assertEquals(Optional.of("26.1.1"), picker.selectedVersion());
        });
    }

    @Test
    void nothingIsSelectedWhileNoVersionMatchesAndClearingBringsTheDefaultBack() throws Exception {
        onPicker(Language.ENGLISH, picker -> {
            picker.setQuery("9.9");
            assertEquals(Optional.empty(), picker.selectedVersion());
            picker.setQuery("");
            assertEquals(Optional.of("26.3"), picker.selectedVersion());
        });
    }

    @Test
    void selectingAHiddenVersionClearsTheSearch() throws Exception {
        onPicker(Language.ENGLISH, picker -> {
            picker.setQuery("26");
            picker.select("1.20.1");
            assertEquals(Optional.of("1.20.1"), picker.selectedVersion());
            assertEquals("", picker.query());
        });
    }

    @Test
    void arrowsMoveThroughVersionsAndSkipSeriesHeadings() throws Exception {
        onPicker(Language.ENGLISH, picker -> {
            picker.move(1);
            assertEquals(Optional.of("26.2"), picker.selectedVersion());
            picker.select("26.1");
            picker.move(1);
            // the heading "1.21.x" sits between 26.1 and 1.21.11
            assertEquals(Optional.of("1.21.11"), picker.selectedVersion());
            picker.move(-1);
            assertEquals(Optional.of("26.1"), picker.selectedVersion());
        });
    }

    @Test
    void arrowsStopAtTheEnds() throws Exception {
        onPicker(Language.ENGLISH, picker -> {
            picker.move(-1);
            assertEquals(Optional.of("26.3"), picker.selectedVersion());
            picker.select("1.20.1");
            picker.move(1);
            assertEquals(Optional.of("1.20.1"), picker.selectedVersion());
        });
    }

    @Test
    void arrowsStayInsideTheNarrowedList() throws Exception {
        onPicker(Language.ENGLISH, picker -> {
            picker.setQuery("1.21");
            picker.move(1);
            assertEquals(Optional.of("1.21.1"), picker.selectedVersion());
            picker.move(1);
            assertTrue(picker.selectedVersion().isPresent());
            assertEquals(Optional.of("1.21.1"), picker.selectedVersion());
        });
    }
}
