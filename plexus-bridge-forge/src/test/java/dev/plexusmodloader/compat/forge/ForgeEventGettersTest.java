package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;

/** The getter the host calls for a pair (ADR-0051 29): covariant bridges lose, access bridges count. */
class ForgeEventGettersTest {

    /** As NeoForge's {@code ScreenEvent$MouseInput}: a public method in a package-private superclass. */
    abstract static class Hidden {
        public double getMouseX() {
            return 1.0;
        }
    }

    /** As NeoForge's public screen event class, which gets an access bridge for {@code getMouseX()}. */
    public static class Visible extends Hidden {}

    /** As NeoForge's player events: a getter of a more specific type next to the inherited one. */
    public static class Base {
        public Object getEntity() {
            return "entity";
        }
    }

    public static class Specific extends Base {
        @Override
        public String getEntity() {
            return "player";
        }
    }

    @Test
    void anAccessBridgeIsCalled() throws Exception {
        Method method = ForgeEventGetters.getter(Visible.class, "getMouseX");
        assertEquals(double.class, method.getReturnType());
        assertEquals(1.0, (double) method.invoke(new Visible()));
    }

    @Test
    void theMostSpecificGetterWinsOverACovariantBridge() throws Exception {
        Method method = ForgeEventGetters.getter(Specific.class, "getEntity");
        assertEquals(String.class, method.getReturnType());
        assertFalse(method.isBridge());
        assertTrue(java.util.Arrays.stream(Specific.class.getMethods())
                .anyMatch(other -> other.getName().equals("getEntity") && other.isBridge()));
    }

    @Test
    void aMissingGetterIsNamed() {
        NoSuchMethodException e =
                assertThrows(NoSuchMethodException.class, () -> ForgeEventGetters.getter(Visible.class, "getMouseY"));
        assertTrue(e.getMessage().endsWith("Visible.getMouseY()"), e.getMessage());
    }
}
