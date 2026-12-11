package com.example.forgeonneoforgelibrarymixin.mixins;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * An injection into a class of one of the game's libraries (Brigadier), not of the game itself, as No Chat Reports does
 * with authlib's {@code YggdrasilUserApiService}. The server registers its commands through it.
 */
@Mixin(value = CommandDispatcher.class, remap = false)
public abstract class CommandDispatcherMixin {

    @Unique
    private static volatile boolean forgeOnNeoForgeLibraryMixin$reported;

    @Inject(method = "register", at = @At("HEAD"))
    private void forgeOnNeoForgeLibraryMixin$firstRegister(
            LiteralArgumentBuilder<?> command, CallbackInfoReturnable<LiteralCommandNode<?>> result) {
        if (!forgeOnNeoForgeLibraryMixin$reported) {
            forgeOnNeoForgeLibraryMixin$reported = true;
            System.out.println(
                    "[forge_on_neoforge_library_mixin] a Forge mixin into the library class CommandDispatcher ran");
        }
    }
}
