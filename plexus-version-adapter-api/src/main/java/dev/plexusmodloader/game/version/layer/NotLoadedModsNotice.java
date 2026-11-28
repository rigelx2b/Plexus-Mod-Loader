package dev.plexusmodloader.game.version.layer;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.util.ArrayList;
import java.util.IllegalFormatException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

/**
 * The notice a player gets once the game has loaded, when mods they installed are not loaded ({@link LoadedModCounts}):
 * a title, a paragraph for each of those mods with its display name, version, loader, code and a one-line reason
 * ({@link NotLoadedReasons}), and where each mod's full reason is. Mods left out as expected (bundled modules a host
 * module stands in for, another build or copy that runs, mods for the other side, ADR-0060) are not in it; the mod list
 * ({@link ModListRows}) and the log show them. The game layers show the notice on the title screen, over it, until the
 * player confirms, so that it is not gone before they read it, as the loading screens' lines are.
 *
 * <p>Counts without a list of mods ({@link LoadedModCounts#mods} empty) give the older notice: a paragraph naming the
 * mods Plexus Mod Loader cannot run on the host's patched game ({@code PLEXUS-COMPAT-224}), and one naming the mods in
 * the mods folder left out for another reason.
 *
 * <p>Each text is a translation key of Plexus Mod Loader's language files ({@link ModCountLines#bundledLanguage}),
 * looked up as {@link ModCountLines} does; a key without text, or text that does not format, falls back to English.
 *
 * <p>Thread: any; no state.
 *
 * @param title the notice's title
 * @param paragraphs its paragraphs, top to bottom
 */
@ApiStability(StabilityLevel.INTERNAL)
public record NotLoadedModsNotice(String title, List<String> paragraphs) {

    /** Key of the title, in English {@link #TITLE_ENGLISH}. */
    public static final String TITLE_KEY = "plexus.notice.not_loaded.title";
    /** Key of the paragraph of mods left out for the host's patch; its one argument is their IDs. */
    public static final String HOST_INCOMPATIBLE_KEY = "plexus.notice.not_loaded.host_incompatible";
    /** Key of the paragraph of mods left out for another reason; its one argument is their IDs or file names. */
    public static final String LEFT_OUT_KEY = "plexus.notice.not_loaded.left_out";
    /** Key of the last paragraph, which says where each mod's reason is. */
    public static final String DETAILS_KEY = "plexus.notice.not_loaded.details";
    /**
     * Key of a mod's paragraph; its arguments are the mod's name and version, its loader, and its code with the
     * reason.
     */
    public static final String MOD_KEY = "plexus.notice.not_loaded.mod";
    /** Key of the paragraph after the named mods when there are more; its argument is how many more. */
    public static final String MORE_KEY = "plexus.notice.not_loaded.more";
    /** Key of the button that opens the mod list from the notice. */
    public static final String MOD_LIST_BUTTON_KEY = "plexus.notice.not_loaded.mod_list";

    /** How many mods the notice names; the mod list has the others. */
    public static final int MAX_NAMED_MODS = 6;

    static final String TITLE_ENGLISH = "Some mods were not loaded";
    static final String HOST_INCOMPATIBLE_ENGLISH = "Not yet supported by Plexus Mod Loader: %s";
    static final String LEFT_OUT_ENGLISH = "Missing a required mod, blocked or unreadable: %s";
    static final String DETAILS_ENGLISH = "The reason for each mod is in logs/latest.log.";
    static final String MOD_ENGLISH = "%1$s (%2$s) - %3$s";
    static final String MORE_ENGLISH = "And %s more, in the mod list.";
    static final String MOD_LIST_BUTTON_ENGLISH = "Mod list";

    public NotLoadedModsNotice {
        paragraphs = List.copyOf(paragraphs);
    }

    /**
     * The notice for {@code counts}; empty when every mod is loaded.
     *
     * @param translations the text of a key in the language to show, or {@code null} when that language has none
     */
    public static Optional<NotLoadedModsNotice> of(LoadedModCounts counts, Function<String, String> translations) {
        if (!counts.mods().isEmpty()) {
            return ofMods(counts, translations);
        }
        List<String> paragraphs = new ArrayList<>(3);
        if (counts.hostIncompatibleMods() > 0) {
            String mods = counts.hostIncompatibleModIds().isEmpty()
                    ? String.valueOf(counts.hostIncompatibleMods())
                    : String.join(", ", counts.hostIncompatibleModIds());
            paragraphs.add(format(translations.apply(HOST_INCOMPATIBLE_KEY), HOST_INCOMPATIBLE_ENGLISH, mods));
        }
        if (!counts.leftOutMods().isEmpty()) {
            paragraphs.add(format(
                    translations.apply(LEFT_OUT_KEY), LEFT_OUT_ENGLISH, String.join(", ", counts.leftOutMods())));
        }
        if (paragraphs.isEmpty()) {
            return Optional.empty();
        }
        paragraphs.add(text(translations.apply(DETAILS_KEY), DETAILS_ENGLISH));
        return Optional.of(new NotLoadedModsNotice(text(translations.apply(TITLE_KEY), TITLE_ENGLISH), paragraphs));
    }

    /** The label of the notice's button that opens the mod list. */
    public static String modListButton(Function<String, String> translations) {
        return text(translations.apply(MOD_LIST_BUTTON_KEY), MOD_LIST_BUTTON_ENGLISH);
    }

    /** The notice of the installed mods in {@code counts}' list that are not loaded. */
    private static Optional<NotLoadedModsNotice> ofMods(LoadedModCounts counts, Function<String, String> translations) {
        List<ModListEntry> notLoaded = counts.mods().stream()
                .filter(mod -> mod.state() == ModListEntry.State.NOT_LOADED)
                .toList();
        if (notLoaded.isEmpty()) {
            return Optional.empty();
        }
        List<String> paragraphs = new ArrayList<>(MAX_NAMED_MODS + 2);
        for (ModListEntry mod : notLoaded.subList(0, Math.min(MAX_NAMED_MODS, notLoaded.size()))) {
            String reason = NotLoadedReasons.of(mod, counts.host(), translations);
            String why = mod.code().isEmpty() ? reason : mod.code() + ": " + reason;
            String loader = mod.loader().isEmpty() ? "?" : mod.loader();
            paragraphs.add(format(translations.apply(MOD_KEY), MOD_ENGLISH, mod.nameAndVersion(), loader, why));
        }
        if (notLoaded.size() > MAX_NAMED_MODS) {
            paragraphs.add(format(
                    translations.apply(MORE_KEY), MORE_ENGLISH, String.valueOf(notLoaded.size() - MAX_NAMED_MODS)));
        }
        paragraphs.add(text(translations.apply(DETAILS_KEY), DETAILS_ENGLISH));
        return Optional.of(new NotLoadedModsNotice(text(translations.apply(TITLE_KEY), TITLE_ENGLISH), paragraphs));
    }

    private static String text(String text, String english) {
        return text != null ? text : english;
    }

    private static String format(String text, String english, String... arguments) {
        if (text != null) {
            try {
                return String.format(Locale.ROOT, text, (Object[]) arguments);
            } catch (IllegalFormatException e) {
                // A resource pack's text that does not take these arguments; the English text is shown instead.
            }
        }
        return String.format(Locale.ROOT, english, (Object[]) arguments);
    }
}
