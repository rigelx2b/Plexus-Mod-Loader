package dev.voidmodloader.internal.transform.engine;

/** Hook target for {@code ReplaceConstantReturnWithStaticCall} tests. */
public final class TestHooks {

    private TestHooks() {}

    public static String brand() {
        return "from-hook";
    }
}
