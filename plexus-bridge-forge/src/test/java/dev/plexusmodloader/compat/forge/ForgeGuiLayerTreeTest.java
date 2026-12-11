package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.jar.JarFile;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * ADR-0051 52: the vanilla HUD layer tree {@code ForgeLayeredDraw.init} builds, read from each pinned Forge release
 * (plexus.forgeEventJars), is the one the host mirrors.
 */
class ForgeGuiLayerTreeTest {

    private static final String PRE_SLEEP =
            "PRE_SLEEP_STACK?[CAMERA_OVERLAY, CROSSHAIR, CHANGE_STRATUM, %s, POTION_EFFECTS," + " BOSS_OVERLAY]";
    private static final String HOTBAR_STACK = "HOTBAR_AND_DECOS[SPECTATOR_HOTBAR, ITEM_HOTBAR, HEALTH_BAR,"
            + " VEHICLE_HEALTH, BACKGROUND, EXPERIENCE_LEVEL, CONTEXTUAL_INFO, SELECTED_ITEM_NAME, SPECTATOR_ACTION]";
    private static final String REST = ", SLEEP_OVERLAY, POST_SLEEP_STACK?[DEMO_OVERLAY, SCOREBOARD, HOTBAR_MESSAGE,"
            + " TITLE_OVERLAY, CHAT_OVERLAY, TAB_LIST, SUBTITLE_OVERLAY], SUBTITLE_OVERLAY]";

    /**
     * As {@code javap -c} shows {@code init} (2026-11-28): the sleep stacks are added with a condition, and the root ends
     * with a second subtitle layer; on 26.1 and 26.1.1 the hotbar is one layer, from 26.1.2 on a stack of its own.
     */
    @ParameterizedTest
    @CsvSource({
        "forge-26.1-, false",
        "forge-26.1.1-, false",
        "forge-26.1.2-, true",
        "forge-26.2-, true",
        "forge-26.3-, true"
    })
    void initBuildsTheTreeOfEachRelease(String release, boolean hotbarStack) throws IOException {
        String expected = "VANILLA_ROOT[" + PRE_SLEEP.formatted(hotbarStack ? HOTBAR_STACK : "HOTBAR_AND_DECOS") + REST;
        assertEquals(expected, show(ForgeGuiLayerTree.parse(drawClass(release))), release);
    }

    static String show(ForgeGuiLayerTree.Stack stack) {
        StringBuilder out = new StringBuilder(stack.field())
                .append(stack.conditional() ? "?" : "")
                .append('[');
        for (int i = 0; i < stack.entries().size(); i++) {
            if (i > 0) {
                out.append(", ");
            }
            switch (stack.entries().get(i)) {
                case ForgeGuiLayerTree.Layer layer -> out.append(layer.field());
                case ForgeGuiLayerTree.Stack nested -> out.append(show(nested));
            }
        }
        return out.append(']').toString();
    }

    static byte[] drawClass(String release) throws IOException {
        try (JarFile jar = new JarFile(jar(release).toFile());
                InputStream input = jar.getInputStream(jar.getJarEntry(ForgeGuiLayerTree.DRAW + ".class"))) {
            return input.readAllBytes();
        }
    }

    static Path jar(String fileNamePrefix) {
        String jars = System.getProperty("plexus.forgeEventJars");
        return Arrays.stream(jars.split(File.pathSeparator))
                .map(Path::of)
                .filter(jar -> jar.getFileName().toString().startsWith(fileNamePrefix))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No " + fileNamePrefix + "* in " + jars));
    }
}
