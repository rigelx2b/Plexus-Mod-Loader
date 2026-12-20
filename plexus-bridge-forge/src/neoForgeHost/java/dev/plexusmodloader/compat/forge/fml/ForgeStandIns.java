package dev.plexusmodloader.compat.forge.fml;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Forge on NeoForge (ADR-0051 106 and 140): calls the adapters' stand-ins for Forge code that never runs next to NeoForge,
 * into which the rule {@code STAND_IN} moved Forge mods' mixins. {@code ForgeGameData} stands in for Forge's {@code
 * GameData.postRegisterEvents()}; it gets Forge's {@code RegisterEvent} for each registry once every Forge mod got it
 * ({@link ForgeRegistration}). {@code ForgeRegistryStandIn} stands in for Forge's {@code ForgeRegistry}: one is in each
 * field of Forge's {@code ForgeRegistries} ({@link #registry}), and from the first registry event on it gets each entry
 * of its registry as Forge's {@code add} would.
 *
 * <p>The first registry event loads the stand-ins, which makes NeoForge's Mixin apply the moved mixins, and then checks
 * that it did ({@link PlexusFml#standInProblems}): if not, the mixins' handlers would never run and Mixin would report
 * nothing, so the launch stops with {@code PLEXUS-COMPAT-320}. It stops the same way when mixins were moved to the
 * registry stand-in but the fields of {@code ForgeRegistries} do not hold it. Without the adapters (a game they do not
 * link against) nothing is called, and the check still stops the launch if a mixin targets Forge's {@code GameData} or
 * {@code ForgeRegistry}.
 *
 * <p>Thread: the thread NeoForge sends registry events on; {@link #registry} on the thread that initializes {@code
 * ForgeRegistries}.
 */
final class ForgeStandIns {

    /** Forge's {@code GameData}, with dots. */
    static final String FORGE_GAME_DATA = "net.minecraftforge.registries.GameData";

    /** Forge's {@code ForgeRegistry}, with dots. */
    static final String FORGE_REGISTRY = "net.minecraftforge.registries.ForgeRegistry";

    static final String GAME_DATA = PlexusFml.STAND_IN_PACKAGE + ".ForgeGameData";

    static final String REGISTRY = PlexusFml.STAND_IN_PACKAGE + ".ForgeRegistryStandIn";

    private static final String REGISTER_EVENT = "net.minecraftforge.registries.RegisterEvent";
    private static final String FORGE_REGISTRIES = "net.minecraftforge.registries.ForgeRegistries";
    private static final String MIXIN_MERGED = "org.spongepowered.asm.mixin.transformer.meta.MixinMerged";

    private static boolean resolved;
    private static MethodHandle gameDataPost;

    /** Why the fields of {@code ForgeRegistries} do not hold the registry stand-in, or {@code null} when they do. */
    private static volatile String registryRefused;

    private static volatile boolean registryMade;

    private ForgeStandIns() {}

    /**
     * Whether {@code standIn} has a public method that is not abstract with {@code method}'s name, parameters and exact
     * return type, the descriptor the JVM links a call of {@code method} to. A covariant override compiled against the
     * same interface has such a bridge method; a method that only returns a narrower type does not, and a call would
     * fail with {@link AbstractMethodError}.
     */
    static boolean answers(Class<?> standIn, Method method) {
        for (Method candidate : standIn.getMethods()) {
            if (!Modifier.isAbstract(candidate.getModifiers())
                    && candidate.getName().equals(method.getName())
                    && candidate.getReturnType() == method.getReturnType()
                    && java.util.Arrays.equals(candidate.getParameterTypes(), method.getParameterTypes())) {
                return true;
            }
        }
        return false;
    }

    /**
     * The object for the field of Forge's {@code ForgeRegistries} for the registry {@code key}: the adapters' stand-in for
     * Forge's {@code ForgeRegistry} with {@code view} behind it, or {@code view} itself when {@code game} has no such
     * stand-in or the stand-in does not answer every member of {@code forgeRegistry}, this launch's {@code
     * IForgeRegistry}.
     */
    static Object registry(ClassLoader game, Class<?> forgeRegistry, Object view, Object key) {
        Class<?> standIn;
        try {
            standIn = Class.forName(REGISTRY, true, game);
        } catch (ClassNotFoundException e) {
            registryRefused = "no " + REGISTRY + " in this game's adapters";
            return view;
        }
        List<String> missing = new ArrayList<>();
        for (Method method : forgeRegistry.getMethods()) {
            if (!Modifier.isAbstract(method.getModifiers())) {
                continue;
            }
            if (!answers(standIn, method)) {
                missing.add(method.getName());
            }
        }
        if (!missing.isEmpty()) {
            registryRefused = REGISTRY + " does not answer " + missing + " of this launch's " + forgeRegistry.getName();
            PlexusFml.log("Forge on NeoForge: " + registryRefused + "; ForgeRegistries keeps the plain views"
                    + " (ADR-0051 140)");
            return view;
        }
        try {
            Object made = MethodHandles.publicLookup()
                    .findStatic(standIn, "of", MethodType.methodType(Object.class, Object.class, Object.class))
                    .invoke(view, key);
            registryMade = true;
            return made;
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(
                    "The stand-in " + REGISTRY + " is not as Plexus Mod Loader built it: " + e, e);
        }
    }

    /**
     * Gives Forge's {@code RegisterEvent} {@code event} to the stand-in for {@code GameData.postRegisterEvents()}; the
     * first time, also starts the registry stand-ins.
     *
     * @throws IllegalStateException with {@code PLEXUS-COMPAT-320} when NeoForge's Mixin did not apply the mixins moved
     *     to a stand-in, a mixin still targets Forge's {@code GameData} or {@code ForgeRegistry}, mixins moved to the
     *     registry stand-in that the fields of {@code ForgeRegistries} do not hold, or NeoForge's Mixin state cannot be
     *     read for that check (ADR-0051 143)
     */
    static synchronized void postRegisterEvents(ClassLoader game, Object event, Consumer<String> log) {
        if (!resolved) {
            // The registry stand-in loads first, so that the check in resolve finds it loaded.
            watchRegistries(game, log);
            gameDataPost = resolve(game, log);
            resolved = true;
        }
        if (gameDataPost == null) {
            return;
        }
        try {
            gameDataPost.invoke(event);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Makes Forge's {@code ForgeRegistries} make its fields, and then has each registry stand-in among them take its
     * registry's entries ({@code watchAll}). A stand-in with mixins merged in while the fields hold plain views stops the
     * launch.
     */
    private static void watchRegistries(ClassLoader game, Consumer<String> log) {
        Class<?> standIn;
        try {
            Class.forName(FORGE_REGISTRIES, true, game);
            standIn = Class.forName(REGISTRY, true, game);
        } catch (ClassNotFoundException e) {
            log.accept("Forge on NeoForge: no stand-in " + REGISTRY + " in this game's adapters (ADR-0051 140)");
            return;
        }
        if (!registryMade) {
            List<String> merged = merged(standIn);
            if (!merged.isEmpty()) {
                throw new IllegalStateException("PLEXUS-COMPAT-320 Forge mixins were moved to " + REGISTRY + " ("
                        + merged + "), but the fields of " + FORGE_REGISTRIES + " do not hold it: " + registryRefused);
            }
            return;
        }
        try {
            int given = (int) MethodHandles.publicLookup()
                    .findStatic(standIn, "watchAll", MethodType.methodType(int.class))
                    .invoke();
            log.accept("Forge on NeoForge: the registry stand-ins in ForgeRegistries took " + given
                    + " existing entries; methods merged in by Mixin: " + merged(standIn) + " (ADR-0051 140)");
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(
                    "The stand-in " + REGISTRY + " is not as Plexus Mod Loader built it: " + e, e);
        }
    }

    /** The methods of {@code type} that Mixin merged in from a mixin. */
    private static List<String> merged(Class<?> type) {
        List<String> merged = new ArrayList<>();
        for (Method method : type.getDeclaredMethods()) {
            for (java.lang.annotation.Annotation annotation : method.getDeclaredAnnotations()) {
                if (annotation.annotationType().getName().equals(MIXIN_MERGED)) {
                    merged.add(method.getName());
                }
            }
        }
        return merged;
    }

    private static MethodHandle resolve(ClassLoader game, Consumer<String> log) {
        MethodHandle post = null;
        try {
            Class<?> standIn = Class.forName(GAME_DATA, true, game);
            Class<?> registerEvent = Class.forName(REGISTER_EVENT, false, game);
            post = MethodHandles.publicLookup()
                    .findStatic(standIn, "post", MethodType.methodType(void.class, registerEvent))
                    .asType(MethodType.methodType(void.class, Object.class));
        } catch (ClassNotFoundException e) {
            log.accept("Forge on NeoForge: no stand-in " + GAME_DATA + " in this game's adapters (ADR-0051 106)");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(
                    "The stand-in " + GAME_DATA + " is not as Plexus Mod Loader built it: " + e, e);
        }
        List<String> problems;
        try {
            problems = PlexusFml.standInProblems(PlexusFml.unhandledTargets(PlexusFml.mixinConfigs(game)));
        } catch (ReflectiveOperationException | RuntimeException e) {
            // ADR-0051 143: without Mixin's state nothing shows that the moved mixins applied, and a mixin that did not
            // apply fails silently, so the launch stops as for a mixin that did not apply.
            throw new IllegalStateException(
                    "PLEXUS-COMPAT-320 could not read NeoForge's Mixin to check the Forge mixins moved to the stand-ins: "
                            + e,
                    e);
        }
        if (!problems.isEmpty()) {
            throw new IllegalStateException(String.join("; ", problems));
        }
        return post;
    }
}
