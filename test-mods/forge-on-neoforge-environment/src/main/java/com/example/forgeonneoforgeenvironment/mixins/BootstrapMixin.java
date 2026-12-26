package com.example.forgeonneoforgeenvironment.mixins;

import com.example.forgeonneoforgeenvironment.ForgeOnNeoForgeEnvironment;
import net.minecraft.server.Bootstrap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Reads Forge's {@code FMLEnvironment.dist} the first time the game bootstraps. */
@Mixin(Bootstrap.class)
public abstract class BootstrapMixin {

    @Unique
    private static volatile boolean forgeOnNeoForgeEnvironment$reported;

    @Inject(method = "bootStrap", at = @At("HEAD"))
    private static void forgeOnNeoForgeEnvironment$bootStrap(CallbackInfo callback) {
        if (!forgeOnNeoForgeEnvironment$reported) {
            forgeOnNeoForgeEnvironment$reported = true;
            ForgeOnNeoForgeEnvironment.bootStrap();
        }
    }
}
