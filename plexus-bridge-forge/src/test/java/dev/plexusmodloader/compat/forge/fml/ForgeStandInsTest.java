package dev.plexusmodloader.compat.forge.fml;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** ADR-0051 140: whether a stand-in answers a member of this launch's {@code IForgeRegistry}. */
final class ForgeStandInsTest {

    /** The launch's interface. */
    interface Registry {
        Collection<String> values();
    }

    /** Returns the interface's type. */
    public static final class Exact {
        public Collection<String> values() {
            return List.of();
        }
    }

    /** A covariant override compiled against the interface: javac adds a bridge with the interface's descriptor. */
    public static final class Covariant implements Registry {
        @Override
        public Set<String> values() {
            return Set.of();
        }
    }

    /** Compiled against another interface that returned {@code Set}: no method has this launch's descriptor. */
    public static final class Narrower {
        public Set<String> values() {
            return Set.of();
        }
    }

    /** Leaves the member abstract. */
    public abstract static class Missing implements Registry {}

    @Test
    void onlyAMethodWithTheInterfacesDescriptorAnswers() throws NoSuchMethodException {
        Method values = Registry.class.getMethod("values");

        assertTrue(ForgeStandIns.answers(Exact.class, values));
        assertTrue(ForgeStandIns.answers(Covariant.class, values));
        assertFalse(ForgeStandIns.answers(Narrower.class, values));
        assertFalse(ForgeStandIns.answers(Missing.class, values));
    }
}
