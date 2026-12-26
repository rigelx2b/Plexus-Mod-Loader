package net.minecraft.util.datafix.fixes;

/** Compile-time stand-in: in the game {@code updateValue} is {@code private static}; never packaged. */
public class OptionsAmbientOcclusionFix {
    public static String updateValue(String value) {
        throw new AssertionError(value);
    }
}
