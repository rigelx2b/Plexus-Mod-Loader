package dev.plexusmodloader.game.version.layer;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IllegalFormatException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * What Plexus Mod Loader's mod list shows, top to bottom (ADR-0060): every mod of the launch whatever its loader
 * ({@link LoadedModCounts#mods}), with its loader, version and whether it runs. First the mods the player installed
 * that do not run, each with its code and a one-line reason ({@link NotLoadedReasons}); then the mods that run, by
 * loader and name, each followed by the mods that came bundled in it; last the other mods left out as expected. The
 * game layers draw these rows; they only wrap and colour them.
 *
 * <p>Texts are translation keys of Plexus Mod Loader's language files, looked up as {@link ModCountLines} does; a key
 * without text, or text that does not format, falls back to English.
 *
 * <p>Thread: any; no state.
 */
@ApiStability(StabilityLevel.INTERNAL)
public final class ModListRows {

    /** Key of the screen's title. */
    public static final String TITLE_KEY = "plexus.mod_list.title";
    /** Key of the line under the title; its arguments are how many mods run, do not run, and are left out. */
    public static final String SUMMARY_KEY = "plexus.mod_list.summary";
    /** Key of the heading over the installed mods that do not run. */
    public static final String NOT_LOADED_HEADING_KEY = "plexus.mod_list.heading.not_loaded";
    /** Key of the heading over the mods that run. */
    public static final String LOADED_HEADING_KEY = "plexus.mod_list.heading.loaded";
    /** Key of the heading over the other mods left out as expected. */
    public static final String LEFT_OUT_HEADING_KEY = "plexus.mod_list.heading.left_out";
    /** Key of a mod's status when it runs. */
    public static final String STATUS_LOADED_KEY = "plexus.mod_list.status.loaded";
    /** Key of a mod's status when it does not run and the player is told. */
    public static final String STATUS_NOT_LOADED_KEY = "plexus.mod_list.status.not_loaded";
    /** Key of a mod's status when it does not run, as expected. */
    public static final String STATUS_LEFT_OUT_KEY = "plexus.mod_list.status.left_out";
    /** Key of the line under a mod some of whose bundled mods do not run; its arguments are how many, of how many. */
    public static final String BUNDLED_LEFT_OUT_KEY = "plexus.mod_list.bundled_left_out";
    /** Key of the line under a bundled mod whose container is not in the list; its argument is the container's ID. */
    public static final String BUNDLED_IN_KEY = "plexus.mod_list.bundled_in";
    /** Key of the button that opens the mod list, on the title screen and the host's mods screen. */
    public static final String BUTTON_KEY = "plexus.mod_list.button";
    /** Key of the line shown when the launch listed no mods. */
    public static final String EMPTY_KEY = "plexus.mod_list.empty";

    static final String TITLE_ENGLISH = "Mods in this game (Plexus Mod Loader)";
    static final String SUMMARY_ENGLISH = "%1$s loaded, %2$s not loaded, %3$s left out as expected";
    static final String NOT_LOADED_HEADING_ENGLISH = "Not loaded";
    static final String LOADED_HEADING_ENGLISH = "Loaded";
    static final String LEFT_OUT_HEADING_ENGLISH = "Left out as expected";
    static final String STATUS_LOADED_ENGLISH = "Loaded";
    static final String STATUS_NOT_LOADED_ENGLISH = "Not loaded";
    static final String STATUS_LEFT_OUT_ENGLISH = "Left out";
    static final String BUNDLED_LEFT_OUT_ENGLISH = "%1$s of its %2$s bundled mods are left out, as expected";
    static final String BUNDLED_IN_ENGLISH = "Bundled in %s";
    static final String BUTTON_ENGLISH = "Plexus Mods";
    static final String EMPTY_ENGLISH = "No mods in this game.";

    /** The loaders in the order the list shows their mods. */
    private static final List<String> LOADER_ORDER = List.of("Plexus", "Fabric", "Quilt", "Forge", "NeoForge");

    /** What a row is, which says how the game layers colour it. */
    public enum Kind {
        /** A section's heading. */
        HEADING,
        /** A mod that runs. */
        LOADED,
        /** An installed mod that does not run. */
        NOT_LOADED,
        /** A mod left out as expected. */
        LEFT_OUT,
        /** A line about the mod above it: its code and reason, or what came bundled in it. */
        DETAIL
    }

    /**
     * One row.
     *
     * @param kind what the row is
     * @param indent how many levels in it sits: {@code 1} for a mod bundled in the one above, {@code 2} for a line about
     *     it
     * @param loader the loader badge ({@code Fabric}); empty for headings and details
     * @param text the mod's name and version, or the heading's or line's text
     * @param status the mod's status ({@code Loaded}); empty for headings and details
     */
    public record Row(Kind kind, int indent, String loader, String text, String status) {

        public Row {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(loader, "loader");
            Objects.requireNonNull(text, "text");
            Objects.requireNonNull(status, "status");
        }
    }

    private ModListRows() {}

    /** The screen's title. */
    public static String title(Function<String, String> translations) {
        return text(translations.apply(TITLE_KEY), TITLE_ENGLISH);
    }

    /** The label of the button that opens the list. */
    public static String button(Function<String, String> translations) {
        return text(translations.apply(BUTTON_KEY), BUTTON_ENGLISH);
    }

    /** The line under the title: how many mods run, do not run, and are left out as expected. */
    public static String summary(LoadedModCounts counts, Function<String, String> translations) {
        long loaded = count(counts, ModListEntry.State.LOADED);
        long notLoaded = count(counts, ModListEntry.State.NOT_LOADED);
        long leftOut = count(counts, ModListEntry.State.LEFT_OUT);
        String text = translations.apply(SUMMARY_KEY);
        if (text != null) {
            try {
                return String.format(Locale.ROOT, text, loaded, notLoaded, leftOut);
            } catch (IllegalFormatException e) {
                // A resource pack's text that does not take the three counts; the English text is shown instead.
            }
        }
        return String.format(Locale.ROOT, SUMMARY_ENGLISH, loaded, notLoaded, leftOut);
    }

    /** The rows, top to bottom; one {@link #EMPTY_KEY} line when the launch listed no mods. */
    public static List<Row> rows(LoadedModCounts counts, Function<String, String> translations) {
        List<ModListEntry> mods = counts.mods();
        if (mods.isEmpty()) {
            return List.of(new Row(Kind.DETAIL, 0, "", text(translations.apply(EMPTY_KEY), EMPTY_ENGLISH), ""));
        }
        Map<String, List<ModListEntry>> bundled = new LinkedHashMap<>();
        List<String> ids = mods.stream().map(ModListEntry::id).toList();
        List<ModListEntry> topLevel = new ArrayList<>();
        List<ModListEntry> orphans = new ArrayList<>();
        for (ModListEntry mod : mods) {
            if (!mod.bundled()) {
                topLevel.add(mod);
            } else if (ids.contains(mod.container()) && !mod.container().equals(mod.id())) {
                bundled.computeIfAbsent(mod.container(), id -> new ArrayList<>())
                        .add(mod);
            } else {
                orphans.add(mod);
            }
        }
        Comparator<ModListEntry> order = Comparator.comparingInt((ModListEntry mod) -> loaderRank(mod.loader()))
                .thenComparing(mod -> mod.name().toLowerCase(Locale.ROOT))
                .thenComparing(ModListEntry::id);
        topLevel.sort(order);
        List<Row> rows = new ArrayList<>();
        String host = counts.host();
        section(
                rows,
                text(translations.apply(NOT_LOADED_HEADING_KEY), NOT_LOADED_HEADING_ENGLISH),
                topLevel.stream()
                        .filter(mod -> mod.state() == ModListEntry.State.NOT_LOADED)
                        .toList(),
                bundled,
                host,
                translations);
        section(
                rows,
                text(translations.apply(LOADED_HEADING_KEY), LOADED_HEADING_ENGLISH),
                topLevel.stream()
                        .filter(mod -> mod.state() == ModListEntry.State.LOADED)
                        .toList(),
                bundled,
                host,
                translations);
        List<ModListEntry> leftOut = new ArrayList<>(topLevel.stream()
                .filter(mod -> mod.state() == ModListEntry.State.LEFT_OUT)
                .toList());
        orphans.sort(order);
        leftOut.addAll(orphans);
        section(
                rows,
                text(translations.apply(LEFT_OUT_HEADING_KEY), LEFT_OUT_HEADING_ENGLISH),
                leftOut,
                bundled,
                host,
                translations);
        return List.copyOf(rows);
    }

    private static void section(
            List<Row> rows,
            String heading,
            List<ModListEntry> mods,
            Map<String, List<ModListEntry>> bundled,
            String host,
            Function<String, String> translations) {
        if (mods.isEmpty()) {
            return;
        }
        rows.add(new Row(Kind.HEADING, 0, "", heading, ""));
        for (ModListEntry mod : mods) {
            addMod(rows, mod, 0, host, translations);
            List<ModListEntry> inside = new ArrayList<>(bundled.getOrDefault(mod.id(), List.of()));
            if (inside.isEmpty()) {
                continue;
            }
            long leftOut = inside.stream()
                    .filter(entry -> entry.state() != ModListEntry.State.LOADED)
                    .count();
            if (leftOut > 0 && mod.state() == ModListEntry.State.LOADED) {
                rows.add(new Row(
                        Kind.DETAIL,
                        1,
                        "",
                        format(
                                translations.apply(BUNDLED_LEFT_OUT_KEY),
                                BUNDLED_LEFT_OUT_ENGLISH,
                                leftOut,
                                inside.size()),
                        ""));
            }
            inside.sort(Comparator.comparing((ModListEntry entry) -> entry.state() != ModListEntry.State.LOADED)
                    .thenComparing(entry -> entry.name().toLowerCase(Locale.ROOT))
                    .thenComparing(ModListEntry::id));
            for (ModListEntry entry : inside) {
                addMod(rows, entry, 1, host, translations);
            }
        }
    }

    private static void addMod(
            List<Row> rows, ModListEntry mod, int indent, String host, Function<String, String> translations) {
        Kind kind = switch (mod.state()) {
            case LOADED -> Kind.LOADED;
            case NOT_LOADED -> Kind.NOT_LOADED;
            case LEFT_OUT -> Kind.LEFT_OUT;
        };
        String status = switch (mod.state()) {
            case LOADED -> text(translations.apply(STATUS_LOADED_KEY), STATUS_LOADED_ENGLISH);
            case NOT_LOADED -> text(translations.apply(STATUS_NOT_LOADED_KEY), STATUS_NOT_LOADED_ENGLISH);
            case LEFT_OUT -> text(translations.apply(STATUS_LEFT_OUT_KEY), STATUS_LEFT_OUT_ENGLISH);
        };
        rows.add(new Row(kind, indent, mod.loader(), mod.nameAndVersion(), status));
        if (mod.state() != ModListEntry.State.LOADED) {
            String reason = NotLoadedReasons.of(mod, host, translations);
            rows.add(new Row(
                    Kind.DETAIL, indent + 1, "", mod.code().isEmpty() ? reason : mod.code() + ": " + reason, ""));
        }
        if (mod.bundled() && indent == 0) {
            rows.add(new Row(
                    Kind.DETAIL,
                    indent + 1,
                    "",
                    format(translations.apply(BUNDLED_IN_KEY), BUNDLED_IN_ENGLISH, mod.container()),
                    ""));
        }
    }

    private static long count(LoadedModCounts counts, ModListEntry.State state) {
        return counts.mods().stream().filter(mod -> mod.state() == state).count();
    }

    private static int loaderRank(String loader) {
        int rank = LOADER_ORDER.indexOf(loader);
        return rank < 0 ? LOADER_ORDER.size() : rank;
    }

    private static String text(String text, String english) {
        return text != null ? text : english;
    }

    private static String format(String text, String english, Object... arguments) {
        if (text != null) {
            try {
                return String.format(Locale.ROOT, text, arguments);
            } catch (IllegalFormatException e) {
                // A resource pack's text that does not take these arguments; the English text is shown instead.
            }
        }
        return String.format(Locale.ROOT, english, arguments);
    }
}
