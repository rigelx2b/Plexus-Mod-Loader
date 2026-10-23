package dev.polymodloader.runtime.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.polymodloader.api.runtime.GameSide;
import dev.polymodloader.compat.bridge.BridgeAssessment;
import dev.polymodloader.compat.bridge.BridgedDependency;
import dev.polymodloader.compat.bridge.BridgedEntrypoint;
import dev.polymodloader.compat.bridge.CompatibilityFinding;
import dev.polymodloader.compat.bridge.CompatibilityStatus;
import dev.polymodloader.compat.bridge.ModLoaderBridge;
import dev.polymodloader.runtime.discovery.ForeignModResolver.ForeignMod;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CrossLoaderModResolverTest {

    /** A bridge with Fabric's built-in IDs and no runtime of its own. */
    private static final ModLoaderBridge BRIDGE = new ModLoaderBridge() {
        @Override
        public String loaderName() {
            return "Fabric";
        }

        @Override
        public String metadataPath() {
            return "fabric.mod.json";
        }

        @Override
        public BridgeAssessment assess(String metadata, GameSide side) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void invokeEntrypoint(BridgedEntrypoint entrypoint, ClassLoader gameClassLoader) {}

        @Override
        public Map<String, String> builtInMods() {
            return Map.of("fabricloader", "0.19.5");
        }

        @Override
        public Map<String, String> unavailableBuiltInMods() {
            return Map.of("mixinextras", "needs Mixin");
        }
    };

    private static BridgedDependency requires(String id, String exactOrStar) {
        return new BridgedDependency(
                id,
                BridgedDependency.Kind.REQUIRED,
                exactOrStar,
                version -> exactOrStar.equals("*") || version.equals(exactOrStar));
    }

    private static BridgedDependency of(BridgedDependency.Kind kind, String id) {
        return new BridgedDependency(id, kind, "*", version -> true);
    }

    private static ForeignMod mod(String id, String version, List<String> provides, BridgedDependency... dependencies) {
        return mod(id, version, provides, List.of(), dependencies);
    }

    private static ForeignMod mod(
            String id,
            String version,
            List<String> provides,
            List<CompatibilityFinding> findings,
            BridgedDependency... dependencies) {
        return new ForeignMod(
                Path.of(id + ".jar"),
                BRIDGE,
                BridgeAssessment.of(
                        "Fabric",
                        id,
                        version,
                        findings,
                        List.of(),
                        provides,
                        List.of(dependencies),
                        CompatibilityStatus.EXPERIMENTAL));
    }

    /** A copy of {@code id} nested in {@code container}'s jar. */
    private static ForeignMod nested(
            ForeignMod container, String id, String version, BridgedDependency... dependencies) {
        ForeignMod mod = mod(id, version, List.of(), dependencies);
        return new ForeignMod(
                Path.of(container.assessment().modId() + "-" + id + ".jar"),
                mod.bridge(),
                mod.assessment(),
                container.jar());
    }

    private static ForeignMod blocked(String id) {
        return mod(id, "1.0.0", List.of(), List.of(new CompatibilityFinding("POLY-COMPAT-101", true, "mixins", "1")));
    }

    private static List<String> statuses(CrossLoaderModResolver.Result result) {
        return result.mods().stream()
                .map(mod -> mod.assessment().modId() + "@" + mod.assessment().version() + "="
                        + mod.assessment().status() + mod.assessment().blockingCodes())
                .toList();
    }

    @Test
    void aNestedModLoadsOnlyWhileItsContainerLoads() {
        ForeignMod container = blocked("bundle");
        ForeignMod lib = nested(container, "lib", "1.0.0");
        CrossLoaderModResolver.Result result =
                resolve(List.of(container, lib, mod("user", "1.0.0", List.of(), requires("lib", "*"))), Map.of());

        assertEquals(
                List.of(
                        "bundle@1.0.0=BLOCKED[POLY-COMPAT-101]",
                        "lib@1.0.0=BLOCKED[POLY-COMPAT-121]",
                        "user@1.0.0=BLOCKED[POLY-COMPAT-114]"),
                statuses(result));
        assertTrue(details(find(result, "lib"), "POLY-COMPAT-121").getFirst().contains("bundle.jar"));
    }

    @Test
    void aContainerWithBlockedNestedModsIsNotedAsPartial() {
        ForeignMod bundle = mod("bundle", "1.0.0", List.of());
        ForeignMod blockedChild = new ForeignMod(
                Path.of("bundle-mixins.jar"), bundle.bridge(), blocked("mixins").assessment(), bundle.jar());
        CrossLoaderModResolver.Result result =
                resolve(List.of(bundle, nested(bundle, "lib", "1.0.0"), blockedChild), Map.of());

        assertEquals(CompatibilityStatus.EXPERIMENTAL, find(result, "bundle").status());
        assertEquals(
                List.of("1 of its 2 nested mods are not loaded, so it works only in part: mixins [POLY-COMPAT-101]"),
                details(find(result, "bundle"), "POLY-COMPAT-124"));
    }

    @Test
    void aDirectlyInstalledCopyWinsOverNestedOnes() {
        ForeignMod bundle = mod("bundle", "1.0.0", List.of());
        CrossLoaderModResolver.Result result =
                resolve(List.of(bundle, nested(bundle, "lib", "2.0.0"), mod("lib", "1.0.0", List.of())), Map.of());

        assertEquals(
                List.of(
                        "bundle@1.0.0=EXPERIMENTAL[]",
                        "lib@2.0.0=BLOCKED[POLY-COMPAT-122]",
                        "lib@1.0.0=EXPERIMENTAL[]"),
                statuses(result));
        assertEquals("1.0.0", result.loadableVersions().get("lib"));
    }

    @Test
    void theNewestNestedCopyIsUsedAndANextOneIfItCannotLoad() {
        ForeignMod first = mod("first", "1.0.0", List.of());
        ForeignMod second = mod("second", "1.0.0", List.of());
        CrossLoaderModResolver.Result newest = resolve(
                List.of(first, nested(first, "lib", "1.2.0"), second, nested(second, "lib", "1.3.0")), Map.of());

        assertEquals("1.3.0", newest.loadableVersions().get("lib"));
        assertTrue(details(newest.mods().get(1).assessment(), "POLY-COMPAT-122")
                .getFirst()
                .contains("1.3.0 from second-lib.jar"));

        ForeignMod blockedSecond = blocked("second");
        CrossLoaderModResolver.Result fallback = resolve(
                List.of(first, nested(first, "lib", "1.2.0"), blockedSecond, nested(blockedSecond, "lib", "1.3.0")),
                Map.of());

        assertEquals("1.2.0", fallback.loadableVersions().get("lib"));
        assertEquals(
                List.of("POLY-COMPAT-121"), fallback.mods().get(3).assessment().blockingCodes());
    }

    @Test
    void aNativeModWinsOverANestedCopyWithItsId() {
        ForeignMod bundle = mod("bundle", "1.0.0", List.of());
        CrossLoaderModResolver.Result result =
                resolve(List.of(bundle, nested(bundle, "native_core", "9.0.0")), Map.of("native_core", "3.1.0"));

        assertEquals(
                List.of("POLY-COMPAT-122"), result.mods().get(1).assessment().blockingCodes());
        assertEquals(
                CompatibilityStatus.EXPERIMENTAL,
                result.mods().get(0).assessment().status());
    }

    private static CrossLoaderModResolver.Result resolve(List<ForeignMod> mods, Map<String, String> natives) {
        return new CrossLoaderModResolver().resolve(mods, natives, List.of(), "26.2", "25", null);
    }

    private static BridgeAssessment find(CrossLoaderModResolver.Result result, String id) {
        return result.mods().stream()
                .map(ForeignMod::assessment)
                .filter(assessment -> assessment.modId().equals(id))
                .findFirst()
                .orElseThrow();
    }

    private static List<String> details(BridgeAssessment assessment, String code) {
        return assessment.findings().stream()
                .filter(finding -> finding.code().equals(code))
                .map(CompatibilityFinding::detail)
                .toList();
    }

    @Test
    void aForeignModMayRequireNativeForeignAndEnvironmentMods() {
        CrossLoaderModResolver.Result result = resolve(
                List.of(
                        mod("lib", "1.0.0", List.of("lib_alias")),
                        mod(
                                "addon",
                                "2.0.0",
                                List.of(),
                                requires("lib_alias", "1.0.0"),
                                requires("native_core", "3.1.0"),
                                requires("minecraft", "26.2"),
                                requires("java", "25"),
                                requires("fabricloader", "0.19.5"))),
                Map.of("native_core", "3.1.0"));

        assertEquals(2, result.loadable().size());
        assertEquals(Map.of("lib", "1.0.0", "lib_alias", "1.0.0", "addon", "2.0.0"), result.loadableVersions());
        assertEquals(Map.of(), result.unavailable());
    }

    @Test
    void blockingCascadesAndEveryReasonIsGiven() {
        ForeignMod broken = mod(
                "broken",
                "1.0.0",
                List.of(),
                List.of(new CompatibilityFinding("POLY-COMPAT-101", true, "mixins", "1 config")));
        CrossLoaderModResolver.Result result = resolve(
                List.of(
                        // Checked first, while 'middle' is still loadable: it must still list 'middle' at the end.
                        mod("top", "1.0.0", List.of(), requires("absent", "*"), requires("middle", "*")),
                        mod("middle", "1.0.0", List.of(), requires("broken", "*")),
                        broken),
                Map.of());

        assertEquals(List.of(), result.loadable());
        List<String> top = details(find(result, "top"), "POLY-COMPAT-114");
        assertEquals(2, top.size(), top::toString);
        assertTrue(top.contains("requires 'absent' *, which is not installed"), top::toString);
        assertTrue(
                top.contains("requires 'middle' *, which is installed but not loaded: Fabric mod middle 1.0.0"
                        + " (middle.jar) is BLOCKED: [POLY-COMPAT-114]"),
                top::toString);
        assertEquals(
                List.of("requires 'broken' *, which is installed but not loaded: Fabric mod broken 1.0.0 (broken.jar)"
                        + " is BLOCKED: [POLY-COMPAT-101]"),
                details(find(result, "middle"), "POLY-COMPAT-114"));
        assertTrue(result.unavailable().containsKey("top"));
    }

    @Test
    void wrongMinecraftJavaOrDependencyVersionsBlock() {
        CrossLoaderModResolver.Result result = resolve(
                List.of(
                        mod("old", "1.0.0", List.of(), requires("minecraft", "1.21.4")),
                        mod("future", "1.0.0", List.of(), requires("java", "26")),
                        mod("picky", "1.0.0", List.of(), requires("native_core", "9.9.9"))),
                Map.of("native_core", "3.1.0"));

        assertEquals(
                List.of("requires Minecraft 1.21.4, but 26.2 is running (the mod was built for another Minecraft"
                        + " version)"),
                details(find(result, "old"), "POLY-COMPAT-114"));
        assertEquals(
                List.of("requires Java 26, but 25 is running"), details(find(result, "future"), "POLY-COMPAT-114"));
        assertEquals(
                List.of("requires 'native_core' 9.9.9, but 3.1.0 is installed"),
                details(find(result, "picky"), "POLY-COMPAT-114"));
    }

    @Test
    void anUnavailableBuiltInModGivesTheBridgesReason() {
        CrossLoaderModResolver.Result result =
                resolve(List.of(mod("fancy", "1.0.0", List.of(), requires("mixinextras", "*"))), Map.of());

        assertEquals(
                List.of("requires 'mixinextras' *, which is installed but not loaded: needs Mixin"),
                details(find(result, "fancy"), "POLY-COMPAT-114"));
    }

    @Test
    void breaksBlocksAndConflictsOnlyWarn() {
        CrossLoaderModResolver.Result result = resolve(
                List.of(
                        mod("a", "1.0.0", List.of(), of(BridgedDependency.Kind.BREAKS, "native_core")),
                        mod("b", "1.0.0", List.of(), of(BridgedDependency.Kind.CONFLICTS, "native_core")),
                        mod("c", "1.0.0", List.of(), of(BridgedDependency.Kind.OPTIONAL, "absent"))),
                Map.of("native_core", "3.1.0"));

        assertEquals(CompatibilityStatus.BLOCKED, find(result, "a").status());
        assertEquals(1, details(find(result, "a"), "POLY-COMPAT-115").size());
        assertEquals(CompatibilityStatus.EXPERIMENTAL, find(result, "b").status());
        assertEquals(1, details(find(result, "b"), "POLY-COMPAT-116").size());
        assertEquals(CompatibilityStatus.EXPERIMENTAL, find(result, "c").status());
    }

    @Test
    void duplicateIdsAcrossLoadersBlockTheForeignMods() {
        CrossLoaderModResolver.Result result = resolve(
                List.of(
                        mod("same", "1.0.0", List.of()),
                        mod("twin", "1.0.0", List.of("same")),
                        mod("native_core", "1.0.0", List.of()),
                        mod("self_alias", "1.0.0", List.of("self_alias"))),
                Map.of("native_core", "3.1.0"));

        assertEquals(CompatibilityStatus.BLOCKED, find(result, "same").status());
        assertEquals(CompatibilityStatus.BLOCKED, find(result, "twin").status());
        assertEquals(CompatibilityStatus.BLOCKED, find(result, "native_core").status());
        assertTrue(details(find(result, "native_core"), "POLY-COMPAT-117")
                .getFirst()
                .contains("Poly Mod"));
        assertEquals(
                CompatibilityStatus.EXPERIMENTAL, find(result, "self_alias").status(), "an alias of itself");
    }

    @Test
    void aModBlockedByTheLinkCheckBlocksItsDependents() {
        List<String> checked = new ArrayList<>();
        CrossLoaderModResolver.Result result = new CrossLoaderModResolver()
                .resolve(
                        List.of(
                                mod("stale", "1.0.0", List.of()),
                                mod("user", "1.0.0", List.of(), requires("stale", "*"))),
                        Map.of(),
                        List.of(Path.of("native.jar")),
                        "26.2",
                        "25",
                        (mod, others) -> {
                            checked.add(mod.assessment().modId() + " with " + others);
                            return mod.assessment().modId().equals("stale")
                                    ? List.of(new CompatibilityFinding("POLY-COMPAT-112", true, "link check", "gone"))
                                    : List.of(new CompatibilityFinding("POLY-COMPAT-113", false, "link check", "note"));
                        });

        assertEquals(List.of(), result.loadable());
        assertTrue(details(find(result, "user"), "POLY-COMPAT-114").getFirst().contains("[POLY-COMPAT-112]"));
        assertTrue(checked.contains("stale with [native.jar, user.jar]"), checked::toString);
        assertEquals(List.of(), details(find(result, "user"), "POLY-COMPAT-113"), "notes only for mods that load");
    }

    @Test
    void notesOfTheLinkCheckAreKeptForModsThatLoad() {
        CrossLoaderModResolver.Result result = new CrossLoaderModResolver()
                .resolve(
                        List.of(mod("fine", "1.0.0", List.of())),
                        Map.of(),
                        List.of(),
                        "26.2",
                        "25",
                        (mod, others) ->
                                List.of(new CompatibilityFinding("POLY-COMPAT-113", false, "link check", "optional")));

        assertEquals(1, result.loadable().size());
        assertEquals(List.of("optional"), details(find(result, "fine"), "POLY-COMPAT-113"));
    }
}
