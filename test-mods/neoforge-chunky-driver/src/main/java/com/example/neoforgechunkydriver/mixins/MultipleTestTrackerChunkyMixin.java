package com.example.neoforgechunkydriver.mixins;

import com.example.neoforgechunkydriver.NeoForgeChunkyDriver;
import net.minecraft.gametest.framework.MultipleTestTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps the game test server running until the driver is done: the tests count as done only then. An injection into
 * {@code isDone} rather than a redirect of its call in {@code GameTestServer.tickServer}, which MixinExtras 0.5.3 (NeoForge
 * 26.1 and 26.1.1) fails to wrap.
 */
@Mixin(MultipleTestTracker.class)
public abstract class MultipleTestTrackerChunkyMixin {

    @Inject(method = "isDone", at = @At("RETURN"), cancellable = true)
    private void neoforgeChunkyDriver$doneAfterChunky(CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ() && !NeoForgeChunkyDriver.done()) {
            result.setReturnValue(false);
        }
    }
}
