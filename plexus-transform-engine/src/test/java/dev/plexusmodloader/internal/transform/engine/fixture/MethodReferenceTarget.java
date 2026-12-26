package dev.plexusmodloader.internal.transform.engine.fixture;

import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Javac-compiled class that {@code CallSiteAndAccessTest} transforms: method references to redirect, which javac
 * writes as {@code invokedynamic} instructions with a method handle of {@code String.trim()}.
 */
public final class MethodReferenceTarget {

    private MethodReferenceTarget() {}

    /** An unbound and a bound reference to {@code String.trim()}, and no call of it. */
    public static String trimmed(String name) {
        Function<String, String> unbound = String::trim;
        Supplier<String> bound = name::trim;
        return unbound.apply(name) + "|" + bound.get();
    }
}
