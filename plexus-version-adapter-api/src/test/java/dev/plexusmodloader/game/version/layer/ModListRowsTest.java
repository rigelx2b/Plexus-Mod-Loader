package dev.plexusmodloader.game.version.layer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.plexusmodloader.game.version.layer.ModListEntry.State;
import dev.plexusmodloader.game.version.layer.ModListRows.Kind;
import dev.plexusmodloader.game.version.layer.ModListRows.Row;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The mod list of a NeoForge 21.1 pack with Fabric mods, as in the 1.21.1 ad shots (ADR-0060). */
class ModListRowsTest {

    static final LoadedModCounts PACK = new LoadedModCounts(0, 3, 0, 0, 2)
            .withMods(
                    List.of(
                            new ModListEntry("jade", "Jade", "15.10.6+neoforge", "NeoForge", State.LOADED, "", ""),
                            new ModListEntry(
                                    "modmenu",
                                    "Mod Menu",
                                    "11.0.5",
                                    "Fabric",
                                    State.NOT_LOADED,
                                    "PLEXUS-COMPAT-224",
                                    ""),
                            new ModListEntry("fabric-api", "Fabric API", "0.116.17", "Fabric", State.LOADED, "", ""),
                            new ModListEntry(
                                    "fabric-screen-api-v1",
                                    "Fabric Screen API (v1)",
                                    "2.0.25",
                                    "Fabric",
                                    State.LEFT_OUT,
                                    "PLEXUS-COMPAT-224",
                                    "fabric-api"),
                            new ModListEntry(
                                    "fabric-api-base",
                                    "Fabric API Base",
                                    "0.4.42",
                                    "Fabric",
                                    State.LOADED,
                                    "",
                                    "fabric-api"),
                            new ModListEntry("zoomify", "Zoomify", "2.15.2", "Fabric", State.LOADED, "", ""),
                            new ModListEntry("yacl", "YetAnotherConfigLib", "3.8.2", "NeoForge", State.LOADED, "", ""),
                            new ModListEntry(
                                    "yet_another_config_lib_v3",
                                    "YetAnotherConfigLib",
                                    "3.8.2+fabric",
                                    "Fabric",
                                    State.LEFT_OUT,
                                    "PLEXUS-COMPAT-139",
                                    "")),
                    "NeoForge");

    @Test
    void installedModsThatDoNotRunComeFirstThenTheLoadedOnesWithWhatCameBundledInThem() {
        List<Row> rows = ModListRows.rows(PACK, key -> null);

        assertEquals(
                List.of(
                        new Row(Kind.HEADING, 0, "", "Not loaded", ""),
                        new Row(Kind.NOT_LOADED, 0, "Fabric", "Mod Menu 11.0.5", "Not loaded"),
                        new Row(
                                Kind.DETAIL,
                                1,
                                "",
                                "PLEXUS-COMPAT-224: Plexus Mod Loader cannot run it on the game as NeoForge patches it yet",
                                ""),
                        new Row(Kind.HEADING, 0, "", "Loaded", ""),
                        new Row(Kind.LOADED, 0, "Fabric", "Fabric API 0.116.17", "Loaded"),
                        new Row(Kind.DETAIL, 1, "", "1 of its 2 bundled mods are left out, as expected", ""),
                        new Row(Kind.LOADED, 1, "Fabric", "Fabric API Base 0.4.42", "Loaded"),
                        new Row(Kind.LEFT_OUT, 1, "Fabric", "Fabric Screen API (v1) 2.0.25", "Left out"),
                        new Row(
                                Kind.DETAIL,
                                2,
                                "",
                                "PLEXUS-COMPAT-224: Plexus Mod Loader cannot run it on the game as NeoForge patches it yet",
                                ""),
                        new Row(Kind.LOADED, 0, "Fabric", "Zoomify 2.15.2", "Loaded"),
                        new Row(Kind.LOADED, 0, "NeoForge", "Jade 15.10.6+neoforge", "Loaded"),
                        new Row(Kind.LOADED, 0, "NeoForge", "YetAnotherConfigLib 3.8.2", "Loaded"),
                        new Row(Kind.HEADING, 0, "", "Left out as expected", ""),
                        new Row(Kind.LEFT_OUT, 0, "Fabric", "YetAnotherConfigLib 3.8.2+fabric", "Left out"),
                        new Row(Kind.DETAIL, 1, "", "PLEXUS-COMPAT-139: NeoForge runs its own build of it", "")),
                rows);
        assertEquals("5 loaded, 1 not loaded, 2 left out as expected", ModListRows.summary(PACK, key -> null));
    }

    @Test
    void theNoticeNamesOnlyTheInstalledModsThatDoNotRunByNameWithCodeAndReason() {
        NotLoadedModsNotice notice = NotLoadedModsNotice.of(PACK, key -> null).orElseThrow();

        assertEquals(
                List.of(
                        "Mod Menu 11.0.5 (Fabric) - PLEXUS-COMPAT-224: Plexus Mod Loader cannot run it on the game as"
                                + " NeoForge patches it yet",
                        "The reason for each mod is in logs/latest.log."),
                notice.paragraphs());
    }

    @Test
    void noNoticeWhenOnlyExpectedModsAreLeftOut() {
        LoadedModCounts quiet = PACK.withMods(
                PACK.mods().stream()
                        .filter(mod -> mod.state() != State.NOT_LOADED)
                        .toList(),
                "NeoForge");

        assertEquals(Optional.empty(), NotLoadedModsNotice.of(quiet, key -> null));
    }

    @Test
    void theNoticeNamesAtMostSixModsAndCountsTheRest() {
        List<ModListEntry> mods = java.util.stream.IntStream.range(0, 8)
                .mapToObj(i ->
                        new ModListEntry("m" + i, "Mod " + i, "", "Fabric", State.NOT_LOADED, "PLEXUS-COMPAT-114", ""))
                .toList();

        List<String> paragraphs = NotLoadedModsNotice.of(PACK.withMods(mods, ""), key -> null)
                .orElseThrow()
                .paragraphs();

        assertEquals(8, paragraphs.size());
        assertEquals("Mod 0 (Fabric) - PLEXUS-COMPAT-114: Needs a mod that is not loaded", paragraphs.getFirst());
        assertEquals("And 2 more, in the mod list.", paragraphs.get(6));
    }

    @Test
    void reasonsWithoutACodeOfPlexusModLoaderAndWithoutAHost() {
        ModListEntry hostLeftOut = new ModListEntry("neoforge_unmet", "", "", "NeoForge", State.NOT_LOADED, "", "");
        ModListEntry unreadable =
                new ModListEntry("broken.jar", "", "", "", State.NOT_LOADED, "PLEXUS-DISCOVERY-003", "");
        ModListEntry unknownCode = new ModListEntry("x", "X", "1", "Fabric", State.NOT_LOADED, "PLEXUS-COMPAT-999", "");

        assertEquals("neoforge_unmet", hostLeftOut.name());
        assertEquals(
                "NeoForge left it out: a mod it needs is missing or has the wrong version",
                NotLoadedReasons.of(hostLeftOut, "NeoForge", key -> null));
        assertEquals("Not a mod file Plexus Mod Loader can read", NotLoadedReasons.of(unreadable, "", key -> null));
        assertEquals(
                "Uses something Plexus Mod Loader cannot run yet", NotLoadedReasons.of(unknownCode, "", key -> null));
        assertEquals(
                "", NotLoadedReasons.of(PACK.mods().getFirst(), "NeoForge", key -> null), "a loaded mod has no reason");
    }

    /** The less common blocking codes each have their own line instead of the general one. */
    @Test
    void lessCommonCodesHaveTheirOwnReason() {
        Map<String, String> keys = new LinkedHashMap<>();
        keys.put("PLEXUS-COMPAT-305", "other_side");
        keys.put("PLEXUS-COMPAT-308", "missing_mod");
        keys.put("PLEXUS-COMPAT-312", "missing_mod");
        keys.put("PLEXUS-COMPAT-201", "loader_not_running");
        keys.put("PLEXUS-COMPAT-206", "loader_not_running");
        keys.put("PLEXUS-COMPAT-216", "loader_not_running");
        keys.put("PLEXUS-COMPAT-221", "forge_and_neoforge");
        keys.put("PLEXUS-COMPAT-112", "game_version");
        keys.put("PLEXUS-COMPAT-118", "java_version");
        keys.put("PLEXUS-COMPAT-100", "damaged");
        keys.put("PLEXUS-COMPAT-123", "damaged");
        keys.put("PLEXUS-COMPAT-132", "damaged");
        keys.put("PLEXUS-COMPAT-200", "damaged");
        keys.put("PLEXUS-COMPAT-300", "damaged");
        keys.put("PLEXUS-COMPAT-126", "game_code");
        keys.put("PLEXUS-COMPAT-140", "game_code");
        keys.put("PLEXUS-COMPAT-141", "host_classes");
        keys.put("PLEXUS-COMPAT-143", "names");
        keys.put("PLEXUS-COMPAT-144", "names");
        keys.put("PLEXUS-COMPAT-307", "not_required");
        keys.put("PLEXUS-COMPAT-146", "bundled_mod");
        for (Map.Entry<String, String> code : keys.entrySet()) {
            ModListEntry entry = new ModListEntry("m", "M", "1", "Fabric", State.NOT_LOADED, code.getKey(), "");
            assertEquals(NotLoadedReasons.KEY_PREFIX + code.getValue(), NotLoadedReasons.key(entry), code.getKey());
        }
    }

    @Test
    void aLoaderThatDoesNotRunIsNamedByTheModsOwnLoader() {
        ModListEntry forgeMod = new ModListEntry("f", "F", "1", "Forge", State.NOT_LOADED, "PLEXUS-COMPAT-206", "");
        ModListEntry neoForgeMod =
                new ModListEntry("n", "N", "1", "NeoForge", State.NOT_LOADED, "PLEXUS-COMPAT-216", "");
        ModListEntry noLoader = new ModListEntry("x", "X", "1", "", State.NOT_LOADED, "PLEXUS-COMPAT-216", "");

        assertEquals(
                "Forge does not run in this game, so its mods do not either",
                NotLoadedReasons.of(forgeMod, "", key -> null));
        assertEquals(
                "NeoForge does not run in this game, so its mods do not either",
                NotLoadedReasons.of(neoForgeMod, "Forge", key -> null));
        assertEquals(
                "Its loader does not run in this game, so its mods do not either",
                NotLoadedReasons.of(noLoader, "", key -> null));
        assertEquals(
                "Its own copy of some NeoForge classes does not match the real ones",
                NotLoadedReasons.of(
                        new ModListEntry("h", "H", "1", "Fabric", State.NOT_LOADED, "PLEXUS-COMPAT-141", ""),
                        "NeoForge",
                        key -> null));
    }

    @Test
    void anEmptyListSaysSo() {
        assertEquals(
                List.of(new Row(Kind.DETAIL, 0, "", "No mods in this game.", "")),
                ModListRows.rows(LoadedModCounts.NONE, key -> null));
    }

    /** Every text has its key in both language files, the English file with the English text. */
    @Test
    void theLanguageFilesHaveEveryText() throws IOException {
        Map<String, String> english = bundled("en_us");
        Map<String, String> korean = bundled("ko_kr");
        Map<String, String> expected = new LinkedHashMap<>(NotLoadedReasons.englishTexts());
        expected.put(ModListRows.TITLE_KEY, ModListRows.TITLE_ENGLISH);
        expected.put(ModListRows.SUMMARY_KEY, ModListRows.SUMMARY_ENGLISH);
        expected.put(ModListRows.NOT_LOADED_HEADING_KEY, ModListRows.NOT_LOADED_HEADING_ENGLISH);
        expected.put(ModListRows.LOADED_HEADING_KEY, ModListRows.LOADED_HEADING_ENGLISH);
        expected.put(ModListRows.LEFT_OUT_HEADING_KEY, ModListRows.LEFT_OUT_HEADING_ENGLISH);
        expected.put(ModListRows.STATUS_LOADED_KEY, ModListRows.STATUS_LOADED_ENGLISH);
        expected.put(ModListRows.STATUS_NOT_LOADED_KEY, ModListRows.STATUS_NOT_LOADED_ENGLISH);
        expected.put(ModListRows.STATUS_LEFT_OUT_KEY, ModListRows.STATUS_LEFT_OUT_ENGLISH);
        expected.put(ModListRows.BUNDLED_LEFT_OUT_KEY, ModListRows.BUNDLED_LEFT_OUT_ENGLISH);
        expected.put(ModListRows.BUNDLED_IN_KEY, ModListRows.BUNDLED_IN_ENGLISH);
        expected.put(ModListRows.BUTTON_KEY, ModListRows.BUTTON_ENGLISH);
        expected.put(ModListRows.EMPTY_KEY, ModListRows.EMPTY_ENGLISH);
        expected.put(NotLoadedModsNotice.MOD_KEY, NotLoadedModsNotice.MOD_ENGLISH);
        expected.put(NotLoadedModsNotice.MORE_KEY, NotLoadedModsNotice.MORE_ENGLISH);
        expected.put(NotLoadedModsNotice.MOD_LIST_BUTTON_KEY, NotLoadedModsNotice.MOD_LIST_BUTTON_ENGLISH);
        for (Map.Entry<String, String> text : expected.entrySet()) {
            assertEquals(text.getValue(), english.get(text.getKey()), text.getKey());
            assertTrue(korean.containsKey(text.getKey()), text.getKey());
        }
        // The Korean texts take the same arguments: a list in Korean shows them formatted.
        List<Row> rows = ModListRows.rows(PACK, korean::get);
        assertEquals("로드되지 않음", rows.getFirst().text());
        assertTrue(
                rows.get(2).text().startsWith("PLEXUS-COMPAT-224: NeoForge"),
                rows.get(2).text());
        assertEquals("로드됨 5개, 로드되지 않음 1개, 예상대로 제외됨 2개", ModListRows.summary(PACK, korean::get));
    }

    private static Map<String, String> bundled(String language) throws IOException {
        try (InputStream in = ModCountLines.bundledLanguage(language).orElseThrow()) {
            return new Gson()
                    .fromJson(
                            new InputStreamReader(in, StandardCharsets.UTF_8),
                            new TypeToken<Map<String, String>>() {}.getType());
        }
    }
}
