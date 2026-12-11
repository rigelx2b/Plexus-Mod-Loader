package dev.plexusmodloader.compat.forge;

import java.lang.reflect.Method;

/**
 * Forge on NeoForge (ADR-0051): which method of a NeoForge event class the host calls for a getter a pair names ({@link
 * ForgeEventPairs.Getter}), so that it calls the method the pre-launch check ({@link ForgeEventPairCheck}) read.
 *
 * <p>Thread: stateless.
 */
public final class ForgeEventGetters {

    private ForgeEventGetters() {}

    /**
     * The public no-argument method {@code name} of {@code type} with the most specific return type. A method javac
     * declared only as a bridge counts too, and loses a tie to one that is not:
     *
     * <ul>
     *   <li>NeoForge's player events declare {@code getEntity()} bridges returning {@code LivingEntity} and {@code
     *       Entity}, next to the getter that returns the player; {@link Class#getMethods} may list a bridge first, and
     *       the player getter is the one picked.
     *   <li>NeoForge's screen events declare {@code getMouseX()} and {@code getKeyEvent()} in package-private
     *       superclasses ({@code ScreenEvent$MouseInput}, {@code ScreenEvent$KeyInput}); the public event classes have
     *       them only as bridges javac adds so that the methods can be called from other packages (ADR-0051 29). The
     *       pre-launch check finds the declarations in the superclasses, with the same return types.
     * </ul>
     *
     * @throws NoSuchMethodException when {@code type} has no such public method
     */
    public static Method getter(Class<?> type, String name) throws NoSuchMethodException {
        Method found = null;
        for (Method method : type.getMethods()) {
            if (!method.getName().equals(name) || method.getParameterCount() != 0) {
                continue;
            }
            if (found == null || moreSpecific(method, found)) {
                found = method;
            }
        }
        if (found == null) {
            throw new NoSuchMethodException(type.getName() + "." + name + "()");
        }
        return found;
    }

    private static boolean moreSpecific(Method method, Method than) {
        Class<?> type = method.getReturnType();
        Class<?> other = than.getReturnType();
        if (type == other) {
            return than.isBridge() && !method.isBridge();
        }
        return other.isAssignableFrom(type);
    }
}
