package dev.plexusmodloader.compat.forge.adapter;

import net.minecraft.util.TriState;
import net.minecraftforge.common.util.Result;

/** Forge's event {@code Result} and NeoForge's {@code TriState}, which have the same three answers. */
final class Results {

    private Results() {}

    static Result forge(TriState neoForge) {
        return switch (neoForge) {
            case TRUE -> Result.ALLOW;
            case FALSE -> Result.DENY;
            case DEFAULT -> Result.DEFAULT;
        };
    }

    static TriState neoForge(Result forge) {
        return switch (forge) {
            case ALLOW -> TriState.TRUE;
            case DENY -> TriState.FALSE;
            case DEFAULT -> TriState.DEFAULT;
        };
    }
}
