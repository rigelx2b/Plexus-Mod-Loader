package dev.plexusmodloader.compat.forge.fml;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.function.Consumer;

/**
 * Forge on NeoForge (ADR-0051 106): calls the adapters' stand-ins for Forge code that never runs next to NeoForge, into
 * which the rule {@code STAND_IN} moved Forge mods' mixins. {@code ForgeGameData} stands in for Forge's {@code
 * GameData.postRegisterEvents()}; it gets Forge's {@code RegisterEvent} for each registry once every Forge mod got it
 * ({@link ForgeRegistration}).
 *
 * <p>The first call loads the stand-in, which makes NeoForge's Mixin apply the moved mixins, and then checks that it did
 * ({@link PlexusFml#standInProblems}): if not, the mixins' handlers would never run and Mixin would report nothing, so
 * the launch stops with {@code PLEXUS-COMPAT-320}. Without the adapters (a game they do not link against) nothing is
 * called, and the check still stops the launch if a mixin targets Forge's {@code GameData}.
 *
 * <p>Thread: the thread NeoForge sends registry events on.
 */
final class ForgeStandIns {

    /** Forge's {@code GameData}, with dots. */
    static final String FORGE_GAME_DATA = "net.minecraftforge.registries.GameData";

    static final String GAME_DATA = PlexusFml.STAND_IN_PACKAGE + ".ForgeGameData";

    private static final String REGISTER_EVENT = "net.minecraftforge.registries.RegisterEvent";

    private static boolean resolved;
    private static MethodHandle gameDataPost;

    private ForgeStandIns() {}

    /**
     * Gives Forge's {@code RegisterEvent} {@code event} to the stand-in for {@code GameData.postRegisterEvents()}.
     *
     * @throws IllegalStateException with {@code PLEXUS-COMPAT-320} when NeoForge's Mixin did not apply the mixins moved
     *     to the stand-in, or a mixin still targets Forge's {@code GameData}
     */
    static synchronized void postRegisterEvents(ClassLoader game, Object event, Consumer<String> log) {
        if (!resolved) {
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
            // Without Mixin's state the check cannot run; the moved mixins may still have applied.
            log.accept(
                    "Forge on NeoForge: could not read NeoForge's Mixin to check the stand-ins (ADR-0051 106): " + e);
            return post;
        }
        if (!problems.isEmpty()) {
            throw new IllegalStateException(String.join("; ", problems));
        }
        return post;
    }
}
