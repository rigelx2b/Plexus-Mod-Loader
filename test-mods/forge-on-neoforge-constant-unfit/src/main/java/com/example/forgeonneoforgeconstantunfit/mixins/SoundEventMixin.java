package com.example.forgeonneoforgeconstantunfit.mixins;

import net.minecraft.sounds.SoundEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Names 17.0f, which SoundEvent.getRange does not load (it loads 16.0f): Mixin would stop the game on it. */
@Mixin(SoundEvent.class)
public abstract class SoundEventMixin {

    @ModifyConstant(method = "getRange", constant = @Constant(floatValue = 17.0f))
    private float forgeOnNeoForgeConstantUnfit$range(float range) {
        return range * 2;
    }
}
