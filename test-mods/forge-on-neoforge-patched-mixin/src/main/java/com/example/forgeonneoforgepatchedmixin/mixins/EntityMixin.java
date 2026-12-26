package com.example.forgeonneoforgepatchedmixin.mixins;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** An injection into {@code canUpdate()}, which MinecraftForge's patch adds to {@code Entity} and NeoForge's does not. */
@Mixin(targets = "net.minecraft.world.entity.Entity")
public abstract class EntityMixin {

    @Inject(method = "canUpdate", at = @At("HEAD"))
    private void forgeOnNeoForgePatchedMixin$canUpdate(CallbackInfoReturnable<Boolean> result) {}
}
