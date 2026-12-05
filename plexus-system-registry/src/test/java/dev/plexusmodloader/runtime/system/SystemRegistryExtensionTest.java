package dev.plexusmodloader.runtime.system;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.api.system.PlexusSystem;
import dev.plexusmodloader.api.system.SystemContext;
import dev.plexusmodloader.api.system.SystemId;
import dev.plexusmodloader.api.system.SystemLifecycle;
import dev.plexusmodloader.api.system.SystemProvider;
import dev.plexusmodloader.api.system.brand.GameBrandExtension;
import dev.plexusmodloader.api.system.brand.GameBrandSystem;
import dev.plexusmodloader.runtime.system.SystemExtensionResolutionTest.LookupExtension;
import dev.plexusmodloader.runtime.system.SystemExtensionResolutionTest.RecipeLookup;
import dev.plexusmodloader.runtime.system.SystemExtensionResolutionTest.RecipeSync;
import dev.plexusmodloader.runtime.system.SystemExtensionResolutionTest.Recipes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Points, extensions, dependencies and lifecycle in {@link SystemRegistry} (ADR-0056). */
class SystemRegistryExtensionTest {

    private static final ClassLoader LOADER = SystemRegistryExtensionTest.class.getClassLoader();
    private static final SystemId CLOCK = new SystemId("test:clock");
    static final List<String> EVENTS = Collections.synchronizedList(new ArrayList<>());

    private final SystemReplacementResolver resolver = new SystemReplacementResolver();

    @AfterEach
    void clearEvents() {
        EVENTS.clear();
        ThrowingBrandExtension.CALLS.set(0);
        FastLookupProvider.POINTS.clear();
    }

    @Test
    void extensionsRunAroundTheReplacementInTheirFixedOrder() {
        SystemRegistry registry = create(
                List.of(BuiltInSystems.gameBrand()),
                SystemExtensionResolutionTest.mod("replacer")
                        .replaces(GameBrandSystem.ID.value(), "", false, ReplacedBrand.class.getName())
                        .build(),
                SystemExtensionResolutionTest.mod("zeta")
                        .extendsPoint(
                                GameBrandSystem.ID.value(),
                                GameBrandSystem.POINT,
                                List.of(),
                                List.of(),
                                ZetaSuffix.class.getName())
                        .build(),
                SystemExtensionResolutionTest.mod("alpha")
                        .extendsPoint(
                                GameBrandSystem.ID.value(),
                                GameBrandSystem.POINT,
                                List.of(),
                                List.of(),
                                AlphaSuffix.class.getName())
                        .build());

        assertEquals("replaced+alpha+zeta", registry.get(GameBrandSystem.class).brand(GameSide.CLIENT));
        SystemRegistry.ActiveSystem active = registry.activeSystems().getFirst();
        assertEquals("replacer", active.providerModId());
        assertEquals(GameBrandSystem.POINT, active.point());
        assertEquals("plexus:game_brand", active.label());
        assertEquals(
                List.of(
                        new SystemRegistry.ActiveExtension("alpha", AlphaSuffix.class.getName()),
                        new SystemRegistry.ActiveExtension("zeta", ZetaSuffix.class.getName())),
                active.extensions());
    }

    @Test
    void extensionsAlsoWrapTheDefault() {
        SystemRegistry registry = create(
                List.of(BuiltInSystems.gameBrand()),
                SystemExtensionResolutionTest.mod("alpha")
                        .extendsPoint(
                                GameBrandSystem.ID.value(),
                                GameBrandSystem.POINT,
                                List.of(),
                                List.of(),
                                AlphaSuffix.class.getName())
                        .build());

        assertEquals("plexus+alpha", registry.get(GameBrandSystem.class).brand(GameSide.DEDICATED_SERVER));
        assertTrue(registry.activeSystems().getFirst().isDefault());
    }

    @Test
    void withoutExtensionsTheImplementationIsNotWrapped() {
        SystemRegistry registry = create(
                List.of(BuiltInSystems.gameBrand()),
                SystemExtensionResolutionTest.mod("replacer")
                        .replaces(GameBrandSystem.ID.value(), "brand", false, ReplacedBrand.class.getName())
                        .build());

        assertSame(ReplacedBrand.INSTANCE, registry.get(GameBrandSystem.class));
    }

    @Test
    void anExtensionThatThrowsIsDisabledAndTheOthersGoOn() {
        SystemRegistry registry = create(
                List.of(BuiltInSystems.gameBrand()),
                SystemExtensionResolutionTest.mod("alpha")
                        .extendsPoint(
                                GameBrandSystem.ID.value(),
                                GameBrandSystem.POINT,
                                List.of(),
                                List.of(),
                                ThrowingBrandExtension.class.getName())
                        .build(),
                SystemExtensionResolutionTest.mod("zeta")
                        .extendsPoint(
                                GameBrandSystem.ID.value(),
                                GameBrandSystem.POINT,
                                List.of(),
                                List.of(),
                                ZetaSuffix.class.getName())
                        .build());

        GameBrandSystem brand = registry.get(GameBrandSystem.class);
        assertEquals("plexus+zeta", brand.brand(GameSide.CLIENT));
        assertEquals("plexus+zeta", brand.brand(GameSide.CLIENT));
        assertEquals(1, ThrowingBrandExtension.CALLS.get(), "a disabled extension is not called again");
    }

    @Test
    void anExtensionReturningAnInvalidBrandIsDisabled() {
        SystemRegistry registry = create(
                List.of(BuiltInSystems.gameBrand()),
                SystemExtensionResolutionTest.mod("blank")
                        .extendsPoint(
                                GameBrandSystem.ID.value(),
                                GameBrandSystem.POINT,
                                List.of(),
                                List.of(),
                                BlankBrandExtension.class.getName())
                        .build());

        assertEquals("plexus", registry.get(GameBrandSystem.class).brand(GameSide.CLIENT));
    }

    @Test
    void anExtensionThatCannotBeCreatedStopsTheLaunch() {
        SystemReplacementResolver.Result resolution = resolve(
                List.of(BuiltInSystems.gameBrand()),
                SystemExtensionResolutionTest.mod("broken")
                        .extendsPoint(
                                GameBrandSystem.ID.value(),
                                GameBrandSystem.POINT,
                                List.of(),
                                List.of(),
                                ReplacedBrand.class.getName())
                        .build());

        SystemRegistry.SystemSetupException failure = assertThrows(
                SystemRegistry.SystemSetupException.class,
                () -> SystemRegistry.create(List.of(BuiltInSystems.gameBrand()), resolution, GameSide.CLIENT, LOADER));

        assertEquals(
                List.of("PLEXUS-SYSTEM-010 system=plexus:game_brand point=brand extension="
                        + ReplacedBrand.class.getName() + " mod=broken: does not implement "
                        + GameBrandExtension.class.getName()),
                failure.problems());
    }

    @Test
    void pointsAreReplacedOneByOneAndLookedUpByTheirContract() {
        SystemDefinition<Recipes> recipes = SystemExtensionResolutionTest.recipes(List.of());
        SystemRegistry registry = create(
                List.of(recipes),
                SystemExtensionResolutionTest.mod("fast")
                        .replaces("test:recipes", "lookup", false, FastLookupProvider.class.getName())
                        .build(),
                SystemExtensionResolutionTest.mod("tagger")
                        .extendsPoint("test:recipes", "lookup", List.of(), List.of(), TagExtension.class.getName())
                        .build());

        assertEquals("fast:stone[tagged]", registry.get(RecipeLookup.class).lookup("stone"));
        assertEquals("default", registry.get(RecipeSync.class).sync());
        assertEquals(
                List.of("test:recipes#lookup", "test:recipes#sync"),
                registry.activeSystems().stream()
                        .map(SystemRegistry.ActiveSystem::label)
                        .toList());
        assertEquals(
                List.of("fast", "plexus"),
                registry.activeSystems().stream()
                        .map(SystemRegistry.ActiveSystem::providerModId)
                        .toList());
        assertEquals(List.of("lookup"), FastLookupProvider.POINTS);
    }

    @Test
    void aWholeReplacementIsCreatedOnceForAllItsPoints() {
        WholeRecipesProvider.CREATED.set(0);
        SystemRegistry registry = create(
                List.of(SystemExtensionResolutionTest.recipes(List.of())),
                SystemExtensionResolutionTest.mod("rewrite")
                        .replaces("test:recipes", "", false, WholeRecipesProvider.class.getName())
                        .build());

        assertEquals("whole:x", registry.get(RecipeLookup.class).lookup("x"));
        assertEquals("whole", registry.get(RecipeSync.class).sync());
        assertEquals(1, WholeRecipesProvider.CREATED.get());
    }

    @Test
    void aPointReplacementMustImplementThePointContract() {
        SystemReplacementResolver.Result resolution = resolve(
                List.of(SystemExtensionResolutionTest.recipes(List.of())),
                SystemExtensionResolutionTest.mod("wrong")
                        .replaces("test:recipes", "sync", false, FastLookupProvider.class.getName())
                        .build());

        SystemRegistry.SystemSetupException failure = assertThrows(
                SystemRegistry.SystemSetupException.class,
                () -> SystemRegistry.create(
                        List.of(SystemExtensionResolutionTest.recipes(List.of())),
                        resolution,
                        GameSide.CLIENT,
                        LOADER));

        String problem = failure.problems().getFirst();
        assertTrue(problem.startsWith("PLEXUS-SYSTEM-003 system=test:recipes provider="), problem);
        assertTrue(problem.endsWith("which does not implement " + RecipeSync.class.getName()), problem);
    }

    @Test
    void requiredSystemsAreCreatedFirstAndOthersCannotBeLookedUp() {
        SystemDefinition<Clock> clock = clock(List.of(GameBrandSystem.ID));
        SystemRegistry registry = SystemRegistry.create(
                List.of(clock, BuiltInSystems.gameBrand(), SystemExtensionResolutionTest.recipes(List.of())),
                new SystemReplacementResolver.Result(java.util.Map.of(), List.of()),
                GameSide.CLIENT,
                LOADER);

        assertEquals("plexus@clock", registry.get(Clock.class).now());
        assertEquals(
                List.of("plexus:game_brand", "test:clock", "test:recipes#lookup", "test:recipes#sync"),
                registry.activeSystems().stream()
                        .map(SystemRegistry.ActiveSystem::label)
                        .toList());
        assertTrue(
                EVENTS.contains("clock could not see recipes: System test:clock may look up only the systems it"
                        + " requires [plexus:game_brand], not the contract " + RecipeLookup.class.getName()),
                EVENTS.toString());
    }

    @Test
    void systemsStartInDependencyOrderAndReportWhatToStop() {
        SystemRegistry registry = SystemRegistry.create(
                List.of(clock(List.of(GameBrandSystem.ID)), BuiltInSystems.gameBrand()),
                new SystemReplacementResolver.Result(java.util.Map.of(), List.of()),
                GameSide.CLIENT,
                LOADER);

        assertTrue(EVENTS.contains("clock started"), EVENTS.toString());
        assertEquals(1, registry.startedSystems().size());
        SystemRegistry.StartedSystem started = registry.startedSystems().getFirst();
        assertEquals(CLOCK, started.systemId());
        started.lifecycle().stop();
        assertEquals("clock stopped", EVENTS.getLast());
    }

    @Test
    void aFailingStartStopsTheLaunchAndStopsWhatAlreadyStarted() {
        SystemDefinition<Clock> clock = clock(List.of());
        SystemDefinition<Clock2> failing = new SystemDefinition<>(
                new SystemId("test:failing"),
                "Failing",
                Clock2.class,
                true,
                context -> new FailingClock(),
                implementation -> Optional.empty(),
                List.of(SystemPointDefinition.fixed("main", Clock2.class, implementation -> Optional.empty())),
                List.of(CLOCK));

        SystemRegistry.SystemSetupException failure = assertThrows(
                SystemRegistry.SystemSetupException.class,
                () -> SystemRegistry.create(
                        List.of(failing, clock),
                        new SystemReplacementResolver.Result(java.util.Map.of(), List.of()),
                        GameSide.CLIENT,
                        LOADER));

        assertTrue(
                failure.problems().getFirst().startsWith("PLEXUS-SYSTEM-003 system=test:failing provider="),
                failure.problems().getFirst());
        assertTrue(failure.problems().getFirst().endsWith("start() threw java.lang.IllegalStateException: no time"));
        assertEquals(
                List.of("clock started", "clock stopped"),
                EVENTS.stream()
                        .filter(event -> !event.startsWith("clock could not see"))
                        .toList());
    }

    @Test
    void definitionsThatRequireEachOtherInACycleAreRejected() {
        SystemDefinition<Clock> clock = clock(List.of(new SystemId("test:failing")));
        SystemDefinition<Clock2> other = new SystemDefinition<>(
                new SystemId("test:failing"),
                "Other",
                Clock2.class,
                true,
                context -> new FailingClock(),
                implementation -> Optional.empty(),
                List.of(SystemPointDefinition.fixed("main", Clock2.class, implementation -> Optional.empty())),
                List.of(CLOCK));

        IllegalStateException failure = assertThrows(
                IllegalStateException.class, () -> SystemRegistry.inDependencyOrder(List.of(clock, other)));
        assertEquals(
                "Systems require each other in a cycle: [test:clock, test:failing, test:clock]", failure.getMessage());
    }

    @Test
    void aDefinitionRequiringAnUnknownSystemIsRejected() {
        IllegalStateException failure = assertThrows(
                IllegalStateException.class,
                () -> SystemRegistry.inDependencyOrder(List.of(clock(List.of(new SystemId("test:missing"))))));
        assertEquals("System test:clock requires test:missing, which is not defined", failure.getMessage());
    }

    @Test
    void theBuiltInSystemsHaveNoDependencyCycle() {
        List<SystemDefinition<?>> ordered = SystemRegistry.inDependencyOrder(BuiltInSystems.definitions());

        assertEquals(BuiltInSystems.definitions().size(), ordered.size());
    }

    @Test
    void theOldContextConstructorSeesNoOtherSystem() {
        SystemContext context = new SystemContext(GameBrandSystem.ID, GameSide.CLIENT, "plexus");

        assertEquals("", context.point());
        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class, () -> context.systems().get(Clock.class));
        assertTrue(failure.getMessage().startsWith("System plexus:game_brand does not require"));
    }

    private SystemRegistry create(
            List<SystemDefinition<?>> definitions, dev.plexusmodloader.runtime.metadata.ModMetadata... mods) {
        return SystemRegistry.create(definitions, resolve(definitions, mods), GameSide.CLIENT, LOADER);
    }

    private SystemReplacementResolver.Result resolve(
            List<SystemDefinition<?>> definitions, dev.plexusmodloader.runtime.metadata.ModMetadata... mods) {
        SystemReplacementResolver.Result result = resolver.resolve(List.of(mods), definitions);
        assertEquals(List.of(), result.problems());
        return result;
    }

    private static SystemDefinition<Clock> clock(List<SystemId> requires) {
        return new SystemDefinition<>(
                CLOCK,
                "Clock",
                Clock.class,
                true,
                context -> {
                    try {
                        context.systems().get(RecipeLookup.class);
                    } catch (IllegalArgumentException e) {
                        EVENTS.add("clock could not see recipes: " + e.getMessage());
                    }
                    String brand = requires.contains(GameBrandSystem.ID)
                            ? context.systems().get(GameBrandSystem.class).brand(context.side())
                            : "none";
                    return new LifecycleClock(brand + "@clock");
                },
                implementation -> Optional.empty(),
                List.of(SystemPointDefinition.fixed("main", Clock.class, implementation -> Optional.empty())),
                requires);
    }

    /** A test system with a start and stop. */
    public interface Clock extends PlexusSystem {
        String now();
    }

    /** A second test system. */
    public interface Clock2 extends PlexusSystem {}

    private record LifecycleClock(String value) implements Clock, SystemLifecycle {
        @Override
        public String now() {
            return value;
        }

        @Override
        public void start() {
            EVENTS.add("clock started");
        }

        @Override
        public void stop() {
            EVENTS.add("clock stopped");
        }
    }

    private static final class FailingClock implements Clock2, SystemLifecycle {
        @Override
        public void start() {
            throw new IllegalStateException("no time");
        }
    }

    public static final class ReplacedBrand implements SystemProvider<GameBrandSystem> {
        static final GameBrandSystem INSTANCE = side -> "replaced";

        @Override
        public GameBrandSystem create(SystemContext context) {
            return INSTANCE;
        }
    }

    public static final class AlphaSuffix implements GameBrandExtension {
        @Override
        public String brand(GameSide side, String brand) {
            return brand + "+alpha";
        }
    }

    public static final class ZetaSuffix implements GameBrandExtension {
        @Override
        public String brand(GameSide side, String brand) {
            return brand + "+zeta";
        }
    }

    public static final class ThrowingBrandExtension implements GameBrandExtension {
        static final AtomicInteger CALLS = new AtomicInteger();

        @Override
        public String brand(GameSide side, String brand) {
            CALLS.incrementAndGet();
            throw new IllegalStateException("broken extension");
        }
    }

    public static final class BlankBrandExtension implements GameBrandExtension {
        @Override
        public String brand(GameSide side, String brand) {
            return " ";
        }
    }

    public static final class FastLookupProvider implements SystemProvider<RecipeLookup> {
        static final List<String> POINTS = Collections.synchronizedList(new ArrayList<>());

        @Override
        public RecipeLookup create(SystemContext context) {
            POINTS.add(context.point());
            return input -> "fast:" + input;
        }
    }

    public static final class TagExtension implements LookupExtension {
        @Override
        public String lookup(String input, String result) {
            return result + "[tagged]";
        }
    }

    public static final class WholeRecipesProvider implements SystemProvider<Recipes> {
        static final AtomicInteger CREATED = new AtomicInteger();

        @Override
        public Recipes create(SystemContext context) {
            CREATED.incrementAndGet();
            return new Recipes() {
                @Override
                public String lookup(String input) {
                    return "whole:" + input;
                }

                @Override
                public String sync() {
                    return "whole";
                }
            };
        }
    }
}
