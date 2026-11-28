package dev.plexusmodloader.game.version.layer;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.util.IllegalFormatException;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * Why a mod does not run, in one short line for the player ({@link NotLoadedModsNotice}, {@link ModListRows}). The log
 * has the full reason; this line only sorts the codes into a few kinds a player can act on: a mod that needs another
 * one, a mod Plexus Mod Loader cannot run next to the host loader yet, a file that is not a mod, and so on.
 *
 * <p>Each kind is a translation key ({@code plexus.mod_list.reason.<kind>}) whose text may take the host loader's name
 * ({@code %s}); a key without text, or text that does not format, falls back to English.
 *
 * <p>Thread: any; no state.
 */
@ApiStability(StabilityLevel.INTERNAL)
public final class NotLoadedReasons {

    /** Prefix of every reason key; the kind follows. */
    public static final String KEY_PREFIX = "plexus.mod_list.reason.";

    private record Kind(String key, String english) {}

    private static final Kind HOST_PATCH =
            new Kind("host_patch", "Plexus Mod Loader cannot run it on the game as %s patches it yet");
    private static final Kind FORGE_ON_NEOFORGE =
            new Kind("forge_on_neoforge", "Uses Forge features that Forge on NeoForge does not run yet");
    private static final Kind MISSING_CODE = new Kind("missing_code", "Uses code from a mod that is not installed");
    private static final Kind MISSING_MOD = new Kind("missing_mod", "Needs a mod that is not loaded");
    private static final Kind CONTAINER = new Kind("container", "Bundled in a mod that is not loaded");
    private static final Kind CONFLICT = new Kind("conflict", "Conflicts with another installed mod");
    private static final Kind OTHER_SIDE = new Kind("other_side", "Only for the other side (client or server)");
    private static final Kind ANOTHER_COPY = new Kind("another_copy", "Another copy of it runs");
    private static final Kind HOST_BUILD = new Kind("host_build", "%s runs its own build of it");
    private static final Kind HOST_REQUIREMENT =
            new Kind("host_requirement", "%s left it out: a mod it needs is missing or has the wrong version");
    private static final Kind NO_BRIDGE = new Kind("no_bridge", "Plexus Mod Loader does not run mods of this kind");
    private static final Kind UNREADABLE = new Kind("unreadable", "Not a mod file Plexus Mod Loader can read");
    private static final Kind UNSUPPORTED = new Kind("unsupported", "Uses something Plexus Mod Loader cannot run yet");

    private static final Map<String, Kind> BY_CODE = Map.ofEntries(
            Map.entry("PLEXUS-COMPAT-224", HOST_PATCH),
            Map.entry("PLEXUS-COMPAT-229", FORGE_ON_NEOFORGE),
            Map.entry("PLEXUS-COMPAT-111", MISSING_CODE),
            Map.entry("PLEXUS-COMPAT-114", MISSING_MOD),
            Map.entry("PLEXUS-COMPAT-121", CONTAINER),
            Map.entry("PLEXUS-COMPAT-115", CONFLICT),
            Map.entry("PLEXUS-COMPAT-117", CONFLICT),
            Map.entry("PLEXUS-COMPAT-108", OTHER_SIDE),
            Map.entry("PLEXUS-COMPAT-122", ANOTHER_COPY),
            Map.entry("PLEXUS-COMPAT-139", HOST_BUILD),
            Map.entry("PLEXUS-COMPAT-209", HOST_REQUIREMENT),
            Map.entry("PLEXUS-COMPAT-217", HOST_REQUIREMENT),
            Map.entry("PLEXUS-COMPAT-001", NO_BRIDGE),
            Map.entry("PLEXUS-COMPAT-205", NO_BRIDGE));

    private NotLoadedReasons() {}

    /**
     * The one-line reason {@code entry} does not run; empty for a mod that runs.
     *
     * @param host the host loader's name ({@code NeoForge}), for the reasons that name it; empty without a host
     * @param translations the text of a key in the language to show, or {@code null} when that language has none
     */
    public static String of(ModListEntry entry, String host, Function<String, String> translations) {
        if (entry.state() == ModListEntry.State.LOADED) {
            return "";
        }
        Kind kind = kind(entry);
        String hostName = host.isBlank() ? (entry.loader().isEmpty() ? "the host loader" : entry.loader()) : host;
        String text = translations.apply(KEY_PREFIX + kind.key());
        if (text != null) {
            try {
                return String.format(Locale.ROOT, text, hostName);
            } catch (IllegalFormatException e) {
                // A resource pack's text that does not take the host's name; the English text is shown instead.
            }
        }
        return String.format(Locale.ROOT, kind.english(), hostName);
    }

    /** The key of {@code entry}'s reason, for tests and language files. */
    static String key(ModListEntry entry) {
        return KEY_PREFIX + kind(entry).key();
    }

    /** Every reason key with its English text, for the language files' test. */
    static Map<String, String> englishTexts() {
        return Map.ofEntries(
                english(HOST_PATCH),
                english(FORGE_ON_NEOFORGE),
                english(MISSING_CODE),
                english(MISSING_MOD),
                english(CONTAINER),
                english(CONFLICT),
                english(OTHER_SIDE),
                english(ANOTHER_COPY),
                english(HOST_BUILD),
                english(HOST_REQUIREMENT),
                english(NO_BRIDGE),
                english(UNREADABLE),
                english(UNSUPPORTED));
    }

    private static Map.Entry<String, String> english(Kind kind) {
        return Map.entry(KEY_PREFIX + kind.key(), kind.english());
    }

    private static Kind kind(ModListEntry entry) {
        Kind kind = BY_CODE.get(entry.code());
        if (kind != null) {
            return kind;
        }
        if (entry.code().startsWith("PLEXUS-DISCOVERY-")) {
            return UNREADABLE;
        }
        // The host leaves out mods that fail its own requirement checks, by ID, without a code of Plexus Mod Loader.
        if (entry.code().isEmpty()
                && (entry.loader().equals("NeoForge") || entry.loader().equals("Forge"))) {
            return HOST_REQUIREMENT;
        }
        return UNSUPPORTED;
    }
}
