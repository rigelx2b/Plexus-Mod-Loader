package com.example.compat.mixin.mixins;

import net.minecraft.util.datafix.fixes.OptionsAmbientOcclusionFix;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** {@code @Inject} at the head of a private static method every supported version has, cancelling it for one argument. */
@Mixin(OptionsAmbientOcclusionFix.class)
public abstract class AmbientOcclusionFixMixin {

    @Inject(method = "updateValue", at = @At("HEAD"), cancellable = true)
    private static void fabricMixin$update(String value, CallbackInfoReturnable<String> result) {
        if (value.equals("PLEXUS_MIXIN")) {
            result.setReturnValue("mixin-was-here");
        }
    }
}
