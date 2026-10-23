package dev.polymodloader.compat.forge;

import dev.polymodloader.api.runtime.GameSide;
import dev.polymodloader.internal.transform.MethodTarget;
import dev.polymodloader.internal.transform.RedirectCall;
import dev.polymodloader.internal.transform.TransformFailurePolicy;
import dev.polymodloader.internal.transform.TransformRuleDefinition;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Shows Poly Mod Loader's branding lines (how many mods each loader loaded) above NeoForge's own at the bottom left of
 * the title screen (ADR-0026), as {@link ForgeTitleBranding} does for MinecraftForge. NeoForge's patch replaces the
 * vanilla version text, which the version adapter's rule {@code poly:client_title_mod_counts} draws the lines over, with
 * its branding: the patched {@code TitleScreen.extractRenderState} hands a consumer that draws one line to {@code
 * BrandingControl.forEachLine(boolean, boolean, BiConsumer<Integer, String>)}, which calls it with each line's index
 * counted up from the bottom and the line; the consumer draws index {@code i} at {@code height - (10 + i * (lineHeight +
 * 1))}, at x = 2, with the title screen's fade. Checked with {@code javap} against the client jar NeoForge 26.2.0.93's
 * installer patched and its universal jar: {@code extractRenderState} makes that call once, with {@code (true, true,
 * consumer)}.
 *
 * <p>The rule {@link #RULE_ID} redirects that call to {@link #forEachLine}, which lets NeoForge draw its lines and then
 * hands NeoForge's consumer Poly Mod Loader's lines with the next indexes. The rule is optional ({@link
 * TransformFailurePolicy#DISABLE_RULE}): if a NeoForge release draws its branding differently, the rule is off and the
 * title screen shows NeoForge's lines only.
 *
 * <p>Thread: {@link #forEachLine} runs on the render thread; {@link #install} once on the launching thread before.
 */
public final class NeoForgeTitleBranding {

    /** The rule that redirects NeoForge's branding call. */
    public static final String RULE_ID = "poly:client_title_mod_counts_neoforge";

    static final String TITLE_SCREEN = "net/minecraft/client/gui/screens/TitleScreen";
    static final String BRANDING_CONTROL = "net/neoforged/neoforge/internal/BrandingControl";

    private static final MethodType FOR_EACH_LINE =
            MethodType.methodType(void.class, boolean.class, boolean.class, BiConsumer.class);

    private static volatile Supplier<List<String>> lines = List::of;
    private static volatile Consumer<String> log = message -> {};
    private static final AtomicBoolean REPORTED = new AtomicBoolean();
    private static volatile MethodHandle neoForgeForEachLine;

    private NeoForgeTitleBranding() {}

    /**
     * The rule for NeoForge's patched client of {@code gameVersion}: the redirect of {@code BrandingControl.forEachLine}
     * in {@code TitleScreen.extractRenderState}. It names the version adapter's rule on the same method as earlier, so
     * the planner combines the two instead of rejecting both; that one's call is not in NeoForge's patch, so it is off.
     */
    static TransformRuleDefinition rule(String gameVersion) {
        return new TransformRuleDefinition(
                RULE_ID,
                "poly",
                gameVersion,
                Set.of(GameSide.CLIENT),
                new MethodTarget(
                        TITLE_SCREEN, "extractRenderState", "(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V"),
                new RedirectCall(
                        new MethodTarget(BRANDING_CONTROL, "forEachLine", FOR_EACH_LINE.toMethodDescriptorString()),
                        0,
                        NeoForgeTitleBranding.class.getName().replace('.', '/'),
                        "forEachLine"),
                TransformFailurePolicy.DISABLE_RULE,
                List.of(ForgeTitleBranding.VANILLA_RULE_ID));
    }

    /**
     * Sets the lines to show (top to bottom) and where to report the first time they are drawn.
     *
     * @param brandingLines called each time the title screen draws its branding
     */
    static void install(Supplier<List<String>> brandingLines, Consumer<String> reporter) {
        lines = Objects.requireNonNull(brandingLines, "brandingLines");
        log = Objects.requireNonNull(reporter, "reporter");
    }

    /**
     * Replaces the patched title screen's call to {@code BrandingControl.forEachLine(includeMinecraft, reverse, line)}:
     * calls it, then {@code line} with Poly Mod Loader's lines, bottom one first, at the indexes after NeoForge's.
     *
     * @throws IllegalStateException when NeoForge's {@code BrandingControl.forEachLine} cannot be found from the title
     *     screen's class loader, which the unchanged call would have failed on as well ({@code POLY-COMPAT-219})
     */
    public static void forEachLine(boolean includeMinecraft, boolean reverse, BiConsumer<Integer, String> line) {
        int[] next = {0};
        BiConsumer<Integer, String> neoForgeLine = (index, text) -> {
            line.accept(index, text);
            next[0] = Math.max(next[0], index + 1);
        };
        try {
            neoForgeForEachLine(line).invokeExact(includeMinecraft, reverse, neoForgeLine);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException("NeoForge's BrandingControl.forEachLine failed", e);
        }
        drawAbove(lines.get(), next[0], line);
    }

    /** Hands {@code line} the lines (top to bottom) at the indexes from {@code firstIndex} up, the bottom one first. */
    static void drawAbove(List<String> polyLines, int firstIndex, BiConsumer<Integer, String> line) {
        for (int i = 0; i < polyLines.size(); i++) {
            line.accept(firstIndex + i, polyLines.get(polyLines.size() - 1 - i));
        }
        if (!polyLines.isEmpty() && REPORTED.compareAndSet(false, true)) {
            log.accept("Title screen: " + polyLines.size() + " line(s) of mod counts drawn above NeoForge's branding: "
                    + String.join(" | ", polyLines));
        }
    }

    /**
     * NeoForge's {@code forEachLine}, found once from the class loader of the title screen's consumer (a lambda of
     * {@code TitleScreen}, so the loader that defines NeoForge's game layer). NeoForge's universal jar is an automatic
     * module, so the class is public in an exported package.
     */
    private static MethodHandle neoForgeForEachLine(Object titleScreenLambda) {
        MethodHandle handle = neoForgeForEachLine;
        if (handle == null) {
            try {
                Class<?> brandingControl = Class.forName(
                        BRANDING_CONTROL.replace('/', '.'),
                        true,
                        titleScreenLambda.getClass().getClassLoader());
                handle = MethodHandles.publicLookup().findStatic(brandingControl, "forEachLine", FOR_EACH_LINE);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(
                        "POLY-COMPAT-219 NeoForge's " + BRANDING_CONTROL.replace('/', '.') + ".forEachLine"
                                + FOR_EACH_LINE + " is not reachable from the title screen",
                        e);
            }
            neoForgeForEachLine = handle;
        }
        return handle;
    }
}
