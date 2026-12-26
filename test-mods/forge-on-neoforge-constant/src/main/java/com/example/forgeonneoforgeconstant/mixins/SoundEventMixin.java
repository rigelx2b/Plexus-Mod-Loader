package com.example.forgeonneoforgeconstant.mixins;

import net.minecraft.sounds.SoundEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Doubles the default range of a sound, as Sound Physics Remastered's mixin of the same method scales it. */
@Mixin(SoundEvent.class)
public abstract class SoundEventMixin {

    @ModifyConstant(method = "getRange", constant = @Constant(floatValue = 16.0f))
    private float forgeOnNeoForgeConstant$range(float range) {
        return range * 2;
    }
}
