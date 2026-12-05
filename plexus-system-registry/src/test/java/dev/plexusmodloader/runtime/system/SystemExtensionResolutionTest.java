package dev.plexusmodloader.runtime.system;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.api.system.PlexusSystem;
import dev.plexusmodloader.api.system.SystemExtension;
import dev.plexusmodloader.api.system.SystemId;
import dev.plexusmodloader.api.system.brand.GameBrandSystem;
import dev.plexusmodloader.runtime.metadata.ModEntrypoints;
import dev.plexusmodloader.runtime.metadata.ModEnvironment;
import dev.plexusmodloader.runtime.metadata.ModId;
import dev.plexusmodloader.runtime.metadata.ModMetadata;
import dev.plexusmodloader.runtime.metadata.SystemExtensionDeclaration;
import dev.plexusmodloader.runtime.metadata.SystemReplacementDeclaration;
import dev.plexusmodloader.runtime.metadata.version.SemanticVersion;
import dev.plexusmodloader.runtime.metadata.version.VersionRange;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Points, point replacements and extension order in {@link SystemReplacementResolver} (ADR-0056). */
class SystemExtensionResolutionTest {

    static final SystemId RECIPES = new SystemId("test:recipes");
    static final SystemPointId LOOKUP = new SystemPointId(RECIPES, "lookup");
    static final SystemPointId SYNC = new SystemPointId(RECIPES, "sync");
    static final SystemPointId BRAND = new SystemPointId(GameBrandSystem.ID, GameBrandSystem.POINT);

    /** Contract of the test system's {@code lookup} point. */
    public interface RecipeLookup extends PlexusSystem {
        String lookup(String input);
    }

    /** Contract of the test system's {@code sync} point. */
    public interface RecipeSync extends PlexusSystem {
        String sync();
    }

    /** The whole test system. */
    public interface Recipes extends RecipeLookup, RecipeSync {}

    /** Extension contract of the {@code lookup} point: may change the result. */
    public interface LookupExtension extends SystemExtension {
        String lookup(String input, String result);
    }

    private final SystemReplacementResolver resolver = new SystemReplacementResolver();

    static SystemDefinition<Recipes> recipes(List<SystemId> requires) {
        return new SystemDefinition<>(
                RECIPES,
                "Recipes",
                Recipes.class,
                true,
                context -> new Recipes() {
                    @Override
                    public String lookup(String input) {
                        return "default:" + input;
                    }

                    @Override
                    public String sync() {
                        return "default";
                    }
                },
                recipes -> Optional.empty(),
                List.of(
                        SystemPointDefinition.extendable(
                                "lookup",
                                RecipeLookup.class,
                                lookup -> Optional.empty(),
                                LookupExtension.class,
                                (active, extensions) -> input -> {
                                    String result = active.lookup(input);
                                    for (ExtensionSlot<LookupExtension> slot : extensions) {
                                        if (slot.enabled()) {
                                            try {
                                                result = slot.extension().lookup(input, result);
                                            } catch (RuntimeException e) {
                                                slot.disable("threw " + e, e);
                                            }
                                        }
                                    }
                                    return result;
                                }),
                        SystemPointDefinition.fixed("sync", RecipeSync.class, sync -> Optional.empty())),
                requires);
    }

    private List<SystemDefinition<?>> definitions() {
        return List.of(BuiltInSystems.gameBrand(), recipes(List.of()));
    }

    @Test
    void aPointReplacementLeavesTheOtherPointsToTheDefault() {
        SystemReplacementResolver.Result result = resolver.resolve(
                List.of(mod("fast_lookup").replaces("lookup", false).build()), definitions());

        assertEquals(List.of(), result.problems());
        assertEquals(Map.of(LOOKUP, result.replacements().get(LOOKUP)), result.replacements());
        assertEquals("fast_lookup", result.replacements().get(LOOKUP).modId());
    }

    @Test
    void aWholeSystemReplacementCoversEveryPoint() {
        SystemReplacementResolver.Result result =
                resolver.resolve(List.of(mod("rewrite").replaces("", false).build()), definitions());

        assertEquals(List.of(), result.problems());
        assertTrue(result.replacements().get(LOOKUP).wholeSystem());
        assertTrue(result.replacements().get(SYNC).wholeSystem());
    }

    @Test
    void replacementsOfDifferentPointsByDifferentModsDoNotConflict() {
        SystemReplacementResolver.Result result = resolver.resolve(
                List.of(
                        mod("fast_lookup").replaces("lookup", false).build(),
                        mod("net_sync").replaces("sync", false).build()),
                definitions());

        assertEquals(List.of(), result.problems());
        assertEquals("fast_lookup", result.replacements().get(LOOKUP).modId());
        assertEquals("net_sync", result.replacements().get(SYNC).modId());
    }

    @Test
    void aWholeReplacementConflictsWithAPointReplacementFromAnotherMod() {
        SystemReplacementResolver.Result result = resolver.resolve(
                List.of(
                        mod("rewrite").replaces("", false).build(),
                        mod("fast_lookup").replaces("lookup", false).build()),
                definitions());

        assertEquals(
                List.of("PLEXUS-SYSTEM-001 system=test:recipes point=lookup: mods [rewrite, fast_lookup] all replace"
                        + " it. Remove all but one, or let one mod depend on the others and set \"override\": true in"
                        + " its replacesSystems entry."),
                result.problems());
        assertEquals("rewrite", result.replacements().get(SYNC).modId(), "the uncontested point is still resolved");
    }

    @Test
    void aDependentModMayOverrideOnePointOfAWholeReplacement() {
        SystemReplacementResolver.Result result = resolver.resolve(
                List.of(
                        mod("rewrite").replaces("", false).build(),
                        mod("pack").depends("rewrite").replaces("lookup", true).build()),
                definitions());

        assertEquals(List.of(), result.problems());
        assertEquals("pack", result.replacements().get(LOOKUP).modId());
        assertEquals(List.of("rewrite"), result.replacements().get(LOOKUP).overriddenModIds());
        assertEquals("rewrite", result.replacements().get(SYNC).modId());
    }

    @Test
    void oneModReplacingAPointTwiceIsReported() {
        SystemReplacementResolver.Result result = resolver.resolve(
                List.of(mod("twice").replaces("", false).replaces("sync", false).build()), definitions());

        assertEquals(1, result.problems().size());
        assertTrue(
                result.problems()
                        .getFirst()
                        .startsWith("PLEXUS-SYSTEM-001 system=test:recipes point=sync: mods [twice] declare more"),
                result.problems().getFirst());
    }

    @Test
    void anUnknownPointIsReportedForReplacementsAndExtensions() {
        SystemReplacementResolver.Result result = resolver.resolve(
                List.of(mod("ghost")
                        .replaces("render", false)
                        .extendsPoint("test:recipes", "render", List.of(), List.of())
                        .build()),
                definitions());

        assertEquals(
                List.of(
                        "PLEXUS-SYSTEM-007 mod=ghost: replaces unknown point render of system test:recipes; its"
                                + " points: [lookup, sync]",
                        "PLEXUS-SYSTEM-007 mod=ghost: extends unknown point render of system test:recipes; its points:"
                                + " [lookup, sync]"),
                result.problems());
    }

    @Test
    void extendingAPointThatAcceptsNoExtensionsIsReported() {
        SystemReplacementResolver.Result result = resolver.resolve(
                List.of(mod("syncer")
                        .extendsPoint("test:recipes", "sync", List.of(), List.of())
                        .build()),
                definitions());

        assertEquals(
                List.of("PLEXUS-SYSTEM-008 mod=syncer: point sync of system test:recipes accepts no extensions"),
                result.problems());
    }

    @Test
    void extendingAnUnknownSystemIsReported() {
        SystemReplacementResolver.Result result = resolver.resolve(
                List.of(mod("ghost")
                        .extendsPoint("test:nothing", "main", List.of(), List.of())
                        .build()),
                definitions());

        assertTrue(result.problems().getFirst().startsWith("PLEXUS-SYSTEM-002 mod=ghost: extends unknown system"));
    }

    @Test
    void extensionsNeverConflictAndDefaultToModIdOrder() {
        SystemReplacementResolver.Result result = resolver.resolve(
                List.of(
                        mod("zeta").extendsLookup().build(),
                        mod("alpha").extendsLookup().build(),
                        mod("mid").extendsLookup().build()),
                definitions());

        assertEquals(List.of(), result.problems());
        assertEquals(List.of("alpha", "mid", "zeta"), modsAt(result, LOOKUP));
        assertEquals(3, result.extensionCount());
    }

    @Test
    void extensionsFollowDependenciesBeforeModId() {
        SystemReplacementResolver.Result result = resolver.resolve(
                List.of(
                        mod("alpha").depends("library").extendsLookup().build(),
                        mod("library").depends("zeta").extendsLookup().build(),
                        mod("zeta").extendsLookup().build()),
                definitions());

        assertEquals(List.of("zeta", "library", "alpha"), modsAt(result, LOOKUP));
    }

    @Test
    void beforeAndAfterWinOverDependencies() {
        SystemReplacementResolver.Result result = resolver.resolve(
                List.of(
                        mod("addon")
                                .depends("base")
                                .extendsPoint("test:recipes", "lookup", List.of("base"), List.of())
                                .build(),
                        mod("base").extendsLookup().build(),
                        mod("late")
                                .extendsPoint("test:recipes", "lookup", List.of(), List.of("base"))
                                .build()),
                definitions());

        assertEquals(List.of(), result.problems());
        assertEquals(List.of("addon", "base", "late"), modsAt(result, LOOKUP));
    }

    @Test
    void theOrderDoesNotDependOnDiscoveryOrder() {
        List<ModMetadata> mods = new ArrayList<>(List.of(
                mod("aa").extendsLookup().build(),
                mod("bb").depends("cc").extendsLookup().build(),
                mod("cc").extendsLookup().build(),
                mod("dd")
                        .extendsPoint("test:recipes", "lookup", List.of("aa"), List.of())
                        .build()));
        List<String> expected = modsAt(resolver.resolve(mods, definitions()), LOOKUP);
        for (int i = 0; i < 5; i++) {
            Collections.rotate(mods, 1);
            assertEquals(expected, modsAt(resolver.resolve(mods, definitions()), LOOKUP));
        }
        Collections.reverse(mods);
        assertEquals(expected, modsAt(resolver.resolve(mods, definitions()), LOOKUP));
        assertEquals(List.of("cc", "bb", "dd", "aa"), expected);
    }

    @Test
    void namesOfModsThatDoNotExtendThePointAreIgnored() {
        SystemReplacementResolver.Result result = resolver.resolve(
                List.of(mod("solo")
                        .extendsPoint("test:recipes", "lookup", List.of("absent"), List.of("also_absent"))
                        .build()),
                definitions());

        assertEquals(List.of(), result.problems());
        assertEquals(List.of("solo"), modsAt(result, LOOKUP));
    }

    @Test
    void oneModsExtensionsKeepTheirDeclarationOrder() {
        SystemReplacementResolver.Result result = resolver.resolve(
                List.of(mod("multi")
                        .extendsPoint("test:recipes", "lookup", List.of(), List.of(), "com.example.Second")
                        .extendsPoint("test:recipes", "lookup", List.of(), List.of(), "com.example.First")
                        .build()),
                definitions());

        assertEquals(
                List.of("com.example.Second", "com.example.First"),
                result.extensions().get(LOOKUP).stream()
                        .map(SystemReplacementResolver.SelectedExtension::extensionClass)
                        .toList());
    }

    @Test
    void aCycleInBeforeAndAfterIsReportedWithTheModsAndThePoint() {
        SystemReplacementResolver.Result result = resolver.resolve(
                List.of(
                        mod("first")
                                .extendsPoint("test:recipes", "lookup", List.of("second"), List.of())
                                .build(),
                        mod("second")
                                .extendsPoint("test:recipes", "lookup", List.of("first"), List.of())
                                .build(),
                        mod("bystander").extendsLookup().build()),
                definitions());

        assertEquals(
                List.of("PLEXUS-SYSTEM-009 system=test:recipes point=lookup: the before/after constraints of mods"
                        + " [first, second] form a cycle. Remove one of them."),
                result.problems());
        assertTrue(result.extensions().isEmpty());
    }

    @Test
    void theBrandSystemAcceptsExtensionsAtItsOnlyPoint() {
        SystemReplacementResolver.Result result = resolver.resolve(
                List.of(mod("suffix")
                        .extendsPoint(GameBrandSystem.ID.value(), GameBrandSystem.POINT, List.of(), List.of())
                        .build()),
                definitions());

        assertEquals(List.of(), result.problems());
        assertEquals(List.of("suffix"), modsAt(result, BRAND));
    }

    private static List<String> modsAt(SystemReplacementResolver.Result result, SystemPointId point) {
        return result.extensions().getOrDefault(point, List.of()).stream()
                .map(SystemReplacementResolver.SelectedExtension::modId)
                .toList();
    }

    static ModBuilder mod(String id) {
        return new ModBuilder(id);
    }

    /** Builds test metadata. */
    static final class ModBuilder {
        private final String id;
        private final List<String> depends = new ArrayList<>();
        private final List<SystemReplacementDeclaration> replacements = new ArrayList<>();
        private final List<SystemExtensionDeclaration> extensions = new ArrayList<>();

        ModBuilder(String id) {
            this.id = id;
        }

        ModBuilder depends(String modId) {
            depends.add(modId);
            return this;
        }

        ModBuilder replaces(String point, boolean override) {
            return replaces(RECIPES.value(), point, override, "com.example." + id + ".Provider");
        }

        ModBuilder replaces(String system, String point, boolean override, String provider) {
            replacements.add(new SystemReplacementDeclaration(system, provider, override, point));
            return this;
        }

        ModBuilder extendsLookup() {
            return extendsPoint(RECIPES.value(), "lookup", List.of(), List.of());
        }

        ModBuilder extendsPoint(String system, String point, List<String> before, List<String> after) {
            return extendsPoint(system, point, before, after, "com.example." + id + ".Extension");
        }

        ModBuilder extendsPoint(
                String system, String point, List<String> before, List<String> after, String extensionClass) {
            extensions.add(new SystemExtensionDeclaration(system, point, extensionClass, before, after));
            return this;
        }

        ModMetadata build() {
            Map<String, VersionRange> ranges = new LinkedHashMap<>();
            depends.forEach(
                    dependency -> ranges.put(dependency, VersionRange.parse("*").orElseThrow()));
            return new ModMetadata(
                    1,
                    new ModId(id),
                    SemanticVersion.parse("1.0.0").orElseThrow(),
                    id,
                    ModEnvironment.BOTH,
                    List.of("26.3"),
                    new ModEntrypoints(List.of(), List.of(), List.of()),
                    ranges,
                    List.of(),
                    List.of("system.provider.replace", "system.provider.extend"),
                    replacements,
                    List.of(),
                    List.of(),
                    extensions);
        }
    }
}
