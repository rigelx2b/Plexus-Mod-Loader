package com.example.compat.mixin.mixins;

import net.minecraft.util.datafix.fixes.OptionsAmbientOcclusionFix;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** {@code @Invoker} for a private static method every supported version has. */
@Mixin(OptionsAmbientOcclusionFix.class)
public interface AmbientOcclusionFixInvoker {

    @Invoker("updateValue")
    static String callUpdateValue(String value) {
        throw new AssertionError("Mixin did not implement the invoker");
    }
}
